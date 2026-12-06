package com.remake.ingredient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.support.IntegrationTestSupport;

// 재료 API. 통합 테스트는 요청 속성으로 로그인 사용자를 넣는다(AuthCookieFilter가 SecurityContext로 옮긴다).
class IngredientApiTest extends IntegrationTestSupport {

	private static final String URL = "/api/v1/user/ingredients";
	private static final LocalDate EXPIRATION = LocalDate.of(2026, 3, 12);

	private Long me;
	private Long other;

	@BeforeEach
	void setUpUsers() {
		me = createUser();
		other = createUser();
	}

	private MockHttpServletRequestBuilder as(Long userId, MockHttpServletRequestBuilder builder) {
		return builder.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId);
	}

	private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String body) {
		return builder.contentType(MediaType.APPLICATION_JSON).content(body);
	}

	private static String createBody() {
		return createBody("우유", "DAIRY_EGG");
	}

	// 요청에는 단위가 없다. 서버가 재료명과 카테고리로 정한다.
	private static String createBody(String name, String categoryCode) {
		return """
				{ "name": "%s", "categoryCode": "%s", "storage": "FRIDGE", "expirationDate": "2026-03-12",
				  "amount": 2, "price": 3000 }
				""".formatted(name, categoryCode);
	}

	private Long createMilk(Long userId) {
		return createIngredient(userId, "DAIRY_EGG", "우유", EXPIRATION, 3000L);
	}

	@Test
	void 로그인_정보가_없으면_401이다() throws Exception {
		mockMvc.perform(get(URL + "/1"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void 재료를_추가하고_상세로_다시_조회한다() throws Exception {
		mockMvc.perform(json(as(me, post(URL)), createBody()))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.name").value("우유"))
				.andExpect(jsonPath("$.categoryCode").value("DAIRY_EGG"))
				.andExpect(jsonPath("$.storage").value("FRIDGE"))
				.andExpect(jsonPath("$.expirationDate").value("2026-03-12"))
				.andExpect(jsonPath("$.imageUrl").value("/images/ingredients/milk.webp"))
				.andExpect(jsonPath("$.unit").value("PACK"))
				.andExpect(jsonPath("$.price").value(3000))
				// 시험용 시계의 오늘(2026-03-04)부터 8일 남아 여유다
				.andExpect(jsonPath("$.dDay").value(8))
				.andExpect(jsonPath("$.status").value("OK"))
				// 사전 단위로 등록했으니 이름을 고치면 단위도 다시 정해지는 재료다(#233)
				.andExpect(jsonPath("$.unitFollowsName").value(true))
				.andExpect(jsonPath("$.isExpirationEstimated").doesNotExist());

		Long id = jdbcTemplate.queryForObject("SELECT id FROM ingredients", Long.class);
		mockMvc.perform(as(me, get(URL + "/" + id)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id))
				.andExpect(jsonPath("$.amount").value(2))
				.andExpect(jsonPath("$.unitFollowsName").value(true));

		// 사전과 다른 단위(장바구니·영수증 예외)로 바꿔 두면 false가 된다
		jdbcTemplate.update("UPDATE ingredients SET unit = 'G' WHERE id = ?", id);
		mockMvc.perform(as(me, get(URL + "/" + id)))
				.andExpect(jsonPath("$.unit").value("G"))
				.andExpect(jsonPath("$.unitFollowsName").value(false));
	}

	@Test
	void 요청에_단위가_들어와도_읽지_않고_서버가_정한_단위로_저장한다() throws Exception {
		String body = """
				{ "name": "우유", "categoryCode": "DAIRY_EGG", "storage": "FRIDGE", "expirationDate": "2026-03-12",
				  "amount": 2, "unit": "G", "price": 3000 }
				""";

		mockMvc.perform(json(as(me, post(URL)), body))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.unit").value("PACK"));
		assertThat(jdbcTemplate.queryForObject("SELECT unit FROM ingredients", String.class)).isEqualTo("PACK");
	}

	@Test
	void 단위_미리보기와_저장된_단위가_같다() throws Exception {
		String[][] cases = { { "대파", "VEGETABLE" }, { "유기농 우유", "DAIRY_EGG" }, { "한돈 앞다리 돼지고기", "MEAT" },
				{ "알수없는재료", "ETC" }, { "유기농 우유", "VEGETABLE" } };
		for (String[] c : cases) {
			String preview = JsonPath.read(mockMvc.perform(as(me, get("/api/v1/user/ingredient-units")
							.param("name", c[0]).param("categoryCode", c[1])))
					.andReturn().getResponse().getContentAsString(), "$.unit");

			mockMvc.perform(json(as(me, post(URL)), createBody(c[0], c[1])))
					.andExpect(status().isCreated())
					.andExpect(jsonPath("$.unit").value(preview));
		}
	}

	@Test
	void 잘못된_입력은_INVALID_INPUT이고_틀린_칸을_알려_준다() throws Exception {
		String body = """
				{ "name": "", "categoryCode": "DAIRY_EGG", "storage": "FRIDGE", "expirationDate": "2026-03-12",
				  "amount": 0, "price": -1 }
				""";

		mockMvc.perform(json(as(me, post(URL)), body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
				.andExpect(jsonPath("$.fieldErrors[?(@.field == 'name')]").exists())
				.andExpect(jsonPath("$.fieldErrors[?(@.field == 'amount')]").exists())
				.andExpect(jsonPath("$.fieldErrors[?(@.field == 'price')]").exists());
	}

	@Test
	void 이름에_NUL_문자가_있으면_INVALID_INPUT이고_저장하지_않는다() throws Exception {
		// NUL 문자는 PostgreSQL이 문자열로 저장하지 못해 검사하지 않으면 500이 된다
		String body = createBody("양\\u0000파", "VEGETABLE");

		mockMvc.perform(json(as(me, post(URL)), body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
				.andExpect(jsonPath("$.fieldErrors[?(@.field == 'name')]").exists());

		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM ingredients WHERE user_id = ?", Integer.class, me))
				.isZero();
		// 거절된 요청은 이벤트도 남기지 않는다
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM events", Integer.class)).isZero();
	}

	@Test
	void 이모지_영문_공백이_든_이름은_NUL_규칙에_걸리지_않고_저장된다() throws Exception {
		for (String name : new String[] { "🥬", "Green Onion", "양파 (국산) 1" }) {
			mockMvc.perform(json(as(me, post(URL)), createBody(name, "VEGETABLE")))
					.andExpect(status().isCreated())
					.andExpect(jsonPath("$.name").value(name));
		}
	}

	@Test
	void 필수값이_빠지면_INVALID_INPUT이다() throws Exception {
		mockMvc.perform(json(as(me, post(URL)), "{ \"name\": \"우유\" }"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
	}

	@Test
	void 다른_사용자의_재료는_조회_수정_삭제_모두_404이다() throws Exception {
		Long id = createMilk(other);

		mockMvc.perform(as(me, get(URL + "/" + id)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("INGREDIENT_NOT_FOUND"));
		mockMvc.perform(json(as(me, patch(URL + "/" + id)), "{ \"storage\": \"FREEZER\" }"))
				.andExpect(status().isNotFound());
		mockMvc.perform(as(me, delete(URL + "/" + id)))
				.andExpect(status().isNotFound());
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM ingredients", Long.class)).isEqualTo(1);
	}

	@Test
	void 수정하면_보낸_값만_바뀐다() throws Exception {
		Long id = createMilk(me);

		String body = """
				{ "name": "  두유  ", "categoryCode": "BEAN_TOFU", "expirationDate": "2026-03-20" }
				""";
		mockMvc.perform(json(as(me, patch(URL + "/" + id)), body))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("두유"))
				.andExpect(jsonPath("$.categoryCode").value("BEAN_TOFU"))
				.andExpect(jsonPath("$.expirationDate").value("2026-03-20"))
				.andExpect(jsonPath("$.dDay").value(16))
				.andExpect(jsonPath("$.status").value("OK"))
				.andExpect(jsonPath("$.storage").value("FRIDGE"))
				.andExpect(jsonPath("$.price").value(3000));
	}

	@Test
	void 가격은_키를_보내지_않으면_그대로이고_null이면_지운다() throws Exception {
		Long id = createMilk(me);

		mockMvc.perform(json(as(me, patch(URL + "/" + id)), "{ \"storage\": \"FREEZER\" }"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.storage").value("FREEZER"))
				.andExpect(jsonPath("$.price").value(3000));

		mockMvc.perform(json(as(me, patch(URL + "/" + id)), "{ \"price\": 2500 }"))
				.andExpect(jsonPath("$.price").value(2500));

		mockMvc.perform(json(as(me, patch(URL + "/" + id)), "{ \"price\": null }"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.price").doesNotExist());
	}

	@Test
	void 수정의_잘못된_입력은_INVALID_INPUT이고_값이_바뀌지_않는다() throws Exception {
		Long id = createMilk(me);

		mockMvc.perform(json(as(me, patch(URL + "/" + id)), "{ \"name\": \"   \", \"price\": -1 }"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
				.andExpect(jsonPath("$.fieldErrors[?(@.field == 'name')]").exists())
				.andExpect(jsonPath("$.fieldErrors[?(@.field == 'price')]").exists());

		assertThat(jdbcTemplate.queryForObject("SELECT name FROM ingredients WHERE id = ?", String.class, id))
				.isEqualTo("우유");
	}

	@Test
	void 수정에서도_이름에_NUL_문자가_있으면_INVALID_INPUT이고_값이_바뀌지_않는다() throws Exception {
		Long id = createMilk(me);

		mockMvc.perform(json(as(me, patch(URL + "/" + id)), "{ \"name\": \"우\\u0000유\" }"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
				.andExpect(jsonPath("$.fieldErrors[?(@.field == 'name')]").exists());

		assertThat(jdbcTemplate.queryForObject("SELECT name FROM ingredients WHERE id = ?", String.class, id))
				.isEqualTo("우유");
	}

	@Test
	void 삭제하면_204이고_다시_조회하면_404이다() throws Exception {
		Long id = createMilk(me);

		mockMvc.perform(as(me, delete(URL + "/" + id))).andExpect(status().isNoContent());
		mockMvc.perform(as(me, get(URL + "/" + id))).andExpect(status().isNotFound());
	}

	@Test
	void 수량을_고치고_사용한_재료는_거부하며_단위는_바꿀_수_없다() throws Exception {
		Long id = createMilk(me);

		mockMvc.perform(json(as(me, patch(URL + "/" + id)), "{ \"amount\": 4, \"unit\": \"KG\" }"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.amount").value(4))
				.andExpect(jsonPath("$.unit").value("EA"));

		// 사용한 기록이 있으면 수량을 고칠 수 없다.
		mockMvc.perform(json(as(me, post(URL + "/" + id + "/consume")), "{ \"type\": \"USED\", \"amount\": 1 }"))
				.andExpect(status().isOk());
		mockMvc.perform(json(as(me, patch(URL + "/" + id)), "{ \"amount\": 9 }"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));

		mockMvc.perform(json(as(me, patch(URL + "/" + id)), "{ \"amount\": 0 }"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors[?(@.field == 'amount')]").exists());
	}

	// 재료 사전은 테스트 사이에 비워지지 않는 기준 데이터라, 이미지를 바꾼 이름은 원래 값으로 되돌린다(#542).
	private final Map<String, String> originalCatalogImages = new java.util.HashMap<>();

	@AfterEach
	void restoreCatalogImages() {
		originalCatalogImages.forEach((name, url) ->
				jdbcTemplate.update("UPDATE ingredient_catalog SET image_url = ? WHERE name = ?", url, name));
	}

	private void setCatalogImage(String name, String imageUrl) {
		if (!originalCatalogImages.containsKey(name)) {
			originalCatalogImages.put(name, jdbcTemplate.queryForObject(
					"SELECT image_url FROM ingredient_catalog WHERE name = ?", String.class, name));
		}
		jdbcTemplate.update("UPDATE ingredient_catalog SET image_url = ? WHERE name = ?", imageUrl, name);
		clearIngredientCatalogCache();
	}

	private String createdImageUrl(String name) throws Exception {
		return JsonPath.read(mockMvc.perform(json(as(me, post(URL)), createBody(name, "DAIRY_EGG")))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.imageUrl");
	}

	@Test
	void 사전_이미지는_등록_시점에_저장되고_사전이_바뀌어도_이전_재료는_그대로다() throws Exception {
		setCatalogImage("우유", "/images/ingredients/milk-v1.png");

		assertThat(createdImageUrl("우유")).isEqualTo("/images/ingredients/milk-v1.png");
		Long first = jdbcTemplate.queryForObject("SELECT id FROM ingredients", Long.class);

		setCatalogImage("우유", "/images/ingredients/milk-v2.png");
		assertThat(createdImageUrl(" 우유 ")).isEqualTo("/images/ingredients/milk-v2.png");

		// 목록·상세는 저장된 스냅샷을 쓰고 사전의 지금 값을 읽지 않는다.
		mockMvc.perform(as(me, get(URL + "/" + first)))
				.andExpect(jsonPath("$.imageUrl").value("/images/ingredients/milk-v1.png"));
		String list = mockMvc.perform(as(me, get(URL))).andExpect(status().isOk()).andReturn().getResponse()
				.getContentAsString();
		List<String> urls = JsonPath.read(list, "$.items[*].imageUrl");
		assertThat(urls).containsExactlyInAnyOrder("/images/ingredients/milk-v1.png",
				"/images/ingredients/milk-v2.png");

		// 일반 수정(수량·보관 위치·소비기한)과 소비는 스냅샷을 바꾸지 않는다.
		mockMvc.perform(json(as(me, patch(URL + "/" + first)),
				"{ \"amount\": 5, \"storage\": \"FREEZER\", \"expirationDate\": \"2026-03-20\" }"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.imageUrl").value("/images/ingredients/milk-v1.png"));
		mockMvc.perform(json(as(me, post(URL + "/" + first + "/consume")), "{ \"type\": \"USED\", \"amount\": 1 }"))
				.andExpect(status().isOk());
		assertThat(jdbcTemplate.queryForObject("SELECT image_url FROM ingredients WHERE id = ?", String.class, first))
				.isEqualTo("/images/ingredients/milk-v1.png");
	}

	@Test
	void 사전에_없거나_이름이_정확히_같지_않거나_이미지가_없으면_카테고리_이미지로_대체한다() throws Exception {
		setCatalogImage("우유", "/images/ingredients/milk-v1.png");
		setCatalogImage("두부", null);

		assertThat(createdImageUrl("유기농 우유")).isEqualTo("/images/categories/dairy-egg.png");
		assertThat(createdImageUrl("사전에없는재료")).isEqualTo("/images/categories/dairy-egg.png");
		assertThat(createdImageUrl("두부")).isEqualTo("/images/categories/dairy-egg.png");
		assertThat(jdbcTemplate.queryForList("SELECT image_url FROM ingredients", String.class))
				.hasSize(3).containsOnlyNulls();
	}

	@Test
	void 이름을_바꾸면_새_사전_이미지를_저장하고_사전에_없으면_기본_이미지를_쓴다() throws Exception {
		createdImageUrl("우유");
		Long id = jdbcTemplate.queryForObject("SELECT id FROM ingredients", Long.class);

		mockMvc.perform(json(as(me, patch(URL + "/" + id)), "{ \"name\": \"달걀\" }"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.imageUrl").value("/images/ingredients/egg.webp"));
		mockMvc.perform(as(me, get(URL + "/" + id)))
				.andExpect(jsonPath("$.imageUrl").value("/images/ingredients/egg.webp"));

		mockMvc.perform(json(as(me, patch(URL + "/" + id)), "{ \"name\": \"사전에없는재료\" }"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.imageUrl").value("/images/categories/dairy-egg.png"));
		assertThat(jdbcTemplate.queryForObject("SELECT image_url FROM ingredients WHERE id = ?", String.class, id))
				.isNull();
	}

	@Test
	void 이미지가_생긴_뒤에도_기존_재료는_채우지_않고_카테고리_이미지를_쓴다() throws Exception {
		setCatalogImage("우유", null);
		Long id = createMilk(me);

		setCatalogImage("우유", "/images/ingredients/milk-v1.png");

		mockMvc.perform(as(me, get(URL + "/" + id)))
				.andExpect(jsonPath("$.imageUrl").value("/images/categories/dairy-egg.png"));
		assertThat(jdbcTemplate.queryForObject("SELECT image_url FROM ingredients WHERE id = ?", String.class, id))
				.isNull();
	}
}
