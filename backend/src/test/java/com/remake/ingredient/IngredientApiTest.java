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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.ingredient.application.port.in.ResolveIngredientUnitUseCase;
import com.remake.ingredient.domain.IngredientCategoryCode;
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

	@Autowired
	private ResolveIngredientUnitUseCase unitPolicy;

	/** 화면이 API 14로 받아 수량 옆에 보여 줄 단위(confirmedUnit) */
	private String shownUnit(String name, String categoryCode) {
		return unitPolicy.resolveUnit(name, IngredientCategoryCode.valueOf(categoryCode)).name();
	}

	private String createBody() {
		return createBody("우유", "DAIRY_EGG");
	}

	// 요청에는 단위가 없다. 서버가 재료명과 카테고리로 정하고, 화면이 보여 준 단위(confirmedUnit)는 꼭 보낸다(#608).
	private String createBody(String name, String categoryCode) {
		return """
				{ "name": "%s", "categoryCode": "%s", "storage": "FRIDGE", "expirationDate": "2026-03-12",
				  "amount": 2, "price": 3000, "confirmedUnit": "%s" }
				""".formatted(name, categoryCode, shownUnit(name, categoryCode));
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
				.andExpect(jsonPath("$.unit").value("ML"))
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
				  "amount": 2, "unit": "G", "price": 3000, "confirmedUnit": "ML" }
				""";

		mockMvc.perform(json(as(me, post(URL)), body))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.unit").value("ML"));
		assertThat(jdbcTemplate.queryForObject("SELECT unit FROM ingredients", String.class)).isEqualTo("ML");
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

	private static String createBodyWithConfirmedUnit(String name, String categoryCode, String confirmedUnit) {
		return """
				{ "name": "%s", "categoryCode": "%s", "storage": "FRIDGE", "expirationDate": "2026-03-12",
				  "amount": 2, "price": 3000, "confirmedUnit": %s }
				""".formatted(name, categoryCode, confirmedUnit == null ? "null" : "\"" + confirmedUnit + "\"");
	}

	private String previewUnit(String name, String categoryCode) throws Exception {
		return JsonPath.read(mockMvc.perform(as(me, get("/api/v1/user/ingredient-units")
						.param("name", name).param("categoryCode", categoryCode)))
				.andReturn().getResponse().getContentAsString(), "$.unit");
	}

	// 사전 단위와 반드시 다른 단위. 사전 값(#608 전환 등)이 바뀌어도 테스트가 그대로 맞게 고정값을 쓰지 않는다
	private static String otherUnit(String unit) {
		return "G".equals(unit) ? "ML" : "G";
	}

	// #607: 화면이 본 단위(confirmedUnit)와 서버가 정한 단위가 같으면 지금처럼 저장한다
	@Test
	void 확인한_단위가_서버_단위와_같으면_저장한다() throws Exception {
		String milkUnit = previewUnit("우유", "DAIRY_EGG");
		mockMvc.perform(json(as(me, post(URL)), createBodyWithConfirmedUnit("우유", "DAIRY_EGG", milkUnit)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.unit").value(milkUnit))
				.andExpect(jsonPath("$.amount").value(2));
	}

	// #607: 화면은 2팩인데 사전이 바뀌어 2g으로 저장되는 일을 막는다
	@Test
	void 확인한_단위가_서버_단위와_다르면_저장하지_않고_confirmedUnit으로_거절한다() throws Exception {
		String stale = otherUnit(previewUnit("우유", "DAIRY_EGG"));
		mockMvc.perform(json(as(me, post(URL)), createBodyWithConfirmedUnit("우유", "DAIRY_EGG", stale)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
				.andExpect(jsonPath("$.fieldErrors.length()").value(1))
				.andExpect(jsonPath("$.fieldErrors[0].field").value("confirmedUnit"))
				.andExpect(jsonPath("$.fieldErrors[0].message").value("등록 단위가 변경되었습니다. 수량을 다시 확인해 주세요."));

		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM ingredients", Long.class)).isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM manual_ingredient_expenses", Long.class))
				.isZero();
	}

	// #608: 단위를 확인하기 전 화면(#617 이전 앱)이 보낸 "우유 2"가 바뀐 사전 단위(ml)로 저장되지 않게, 화면 단위가 없으면 저장하지 않는다
	@Test
	void 추가에서_확인한_단위가_없으면_저장하지_않는다() throws Exception {
		mockMvc.perform(json(as(me, post(URL)), createBodyWithConfirmedUnit("우유", "DAIRY_EGG", null)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
				.andExpect(jsonPath("$.fieldErrors[0].field").value("confirmedUnit"))
				.andExpect(jsonPath("$.fieldErrors[0].message").value("앱을 새로 고친 뒤 다시 저장해 주세요."));
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM ingredients", Integer.class)).isZero();
	}

	@Test
	void 수정에서_이름이나_카테고리를_바꾸면서_확인한_단위가_없으면_아무것도_바꾸지_않는다() throws Exception {
		Long id = createMilk(me);

		for (String body : new String[] { "{ \"name\": \"대파\" }", "{ \"categoryCode\": \"VEGETABLE\", \"amount\": 3 }" }) {
			mockMvc.perform(json(as(me, patch(URL + "/" + id)), body))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.fieldErrors[0].field").value("confirmedUnit"))
					.andExpect(jsonPath("$.fieldErrors[0].message").value("앱을 새로 고친 뒤 다시 저장해 주세요."));
		}
		assertThat(jdbcTemplate.queryForObject("SELECT name FROM ingredients WHERE id = ?", String.class, id))
				.isEqualTo("우유");
		assertThat(jdbcTemplate.queryForObject("SELECT amount FROM ingredients WHERE id = ?", java.math.BigDecimal.class, id))
				.isEqualByComparingTo("1");

		// 이름·카테고리를 바꾸지 않는 수정은 지금처럼 단위 없이도 된다
		mockMvc.perform(json(as(me, patch(URL + "/" + id)), "{ \"storage\": \"FREEZER\" }"))
				.andExpect(status().isOk());
	}

	@Test
	void 확인한_단위가_단위_목록에_없으면_INVALID_INPUT이다() throws Exception {
		mockMvc.perform(json(as(me, post(URL)), createBodyWithConfirmedUnit("우유", "DAIRY_EGG", "BOX")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));

		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM ingredients", Long.class)).isZero();
	}

	// #607: 수정에서 이름·카테고리를 바꿔 단위가 다시 정해질 때도 화면이 본 단위와 견준다
	@Test
	void 수정에서_이름을_바꿔_정해진_단위가_확인한_단위와_다르면_아무것도_바꾸지_않는다() throws Exception {
		mockMvc.perform(json(as(me, post(URL)), createBody())).andExpect(status().isCreated());
		Long id = jdbcTemplate.queryForObject("SELECT id FROM ingredients", Long.class);
		String milkUnit = previewUnit("우유", "DAIRY_EGG");
		String scallionUnit = previewUnit("대파", "VEGETABLE");
		assertThat(scallionUnit).isNotEqualTo(milkUnit);

		String stale = """
				{ "name": "대파", "categoryCode": "VEGETABLE", "amount": 3, "price": 1000, "confirmedUnit": "%s" }
				""".formatted(milkUnit);
		mockMvc.perform(json(as(me, patch(URL + "/" + id)), stale))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
				.andExpect(jsonPath("$.fieldErrors[0].field").value("confirmedUnit"));

		Map<String, Object> row = jdbcTemplate.queryForMap(
				"SELECT name, unit, amount, price FROM ingredients WHERE id = ?", id);
		assertThat(row.get("name")).isEqualTo("우유");
		assertThat(row.get("unit")).isEqualTo(milkUnit);
		assertThat(((java.math.BigDecimal) row.get("amount")).compareTo(java.math.BigDecimal.valueOf(2))).isZero();
		assertThat(((Number) row.get("price")).longValue()).isEqualTo(3000L);

		String confirmed = """
				{ "name": "대파", "categoryCode": "VEGETABLE", "amount": 3, "confirmedUnit": "%s" }
				""".formatted(scallionUnit);
		mockMvc.perform(json(as(me, patch(URL + "/" + id)), confirmed))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("대파"))
				.andExpect(jsonPath("$.unit").value(scallionUnit))
				.andExpect(jsonPath("$.amount").value(3));
	}

	// #607: 사전과 다른 단위를 가진 재료(#233)는 이름을 바꿔도 단위가 그대로라, 지금 단위를 보내면 저장된다
	@Test
	void 수정에서_단위를_그대로_두는_재료는_지금_단위로_확인한다() throws Exception {
		mockMvc.perform(json(as(me, post(URL)), createBody())).andExpect(status().isCreated());
		Long id = jdbcTemplate.queryForObject("SELECT id FROM ingredients", Long.class);
		String kept = otherUnit(previewUnit("저지방 우유", "DAIRY_EGG"));
		jdbcTemplate.update("UPDATE ingredients SET unit = ? WHERE id = ?", kept, id);

		mockMvc.perform(json(as(me, patch(URL + "/" + id)),
						"{ \"name\": \"저지방 우유\", \"confirmedUnit\": \"%s\" }".formatted(kept)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("저지방 우유"))
				.andExpect(jsonPath("$.unit").value(kept));

		mockMvc.perform(json(as(me, patch(URL + "/" + id)), "{ \"storage\": \"FREEZER\" }"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.unit").value(kept));
	}

	// #607 리뷰: 수정 화면을 연 뒤 사전이 바뀌면(#608 전환 직후) unitFollowsName이 true에서 false가 된다.
	// 서버는 저장 시점의 사전으로 판단해 단위를 그대로 두므로, 화면은 상세(API 13)를 다시 받아 지금 단위로 확인해야 한다
	@Test
	void 사전이_바뀌어_unitFollowsName이_false가_된_재료는_이름을_바꿔도_지금_단위로_확인한다() throws Exception {
		mockMvc.perform(json(as(me, post(URL)), createBody())).andExpect(status().isCreated());
		Long id = jdbcTemplate.queryForObject("SELECT id FROM ingredients", Long.class);
		mockMvc.perform(as(me, get(URL + "/" + id))).andExpect(jsonPath("$.unitFollowsName").value(true));

		String original = jdbcTemplate.queryForObject("SELECT unit FROM ingredient_catalog WHERE name = '우유'", String.class);
		String changed = otherUnit(original);
		jdbcTemplate.update("UPDATE ingredient_catalog SET unit = ? WHERE name = '우유'", changed);
		clearIngredientCatalogCache();
		try {
			assertThat(previewUnit("저지방 우유", "DAIRY_EGG")).isEqualTo(changed);
			mockMvc.perform(as(me, get(URL + "/" + id)))
					.andExpect(jsonPath("$.unit").value(original))
					.andExpect(jsonPath("$.unitFollowsName").value(false));

			// 처음 상세(unitFollowsName=true)를 믿고 API 14의 새 단위를 보내면 거절되고, 아무것도 바뀌지 않는다
			mockMvc.perform(json(as(me, patch(URL + "/" + id)),
							"{ \"name\": \"저지방 우유\", \"confirmedUnit\": \"%s\" }".formatted(changed)))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.fieldErrors[0].field").value("confirmedUnit"));
			assertThat(jdbcTemplate.queryForObject("SELECT name FROM ingredients WHERE id = ?", String.class, id))
					.isEqualTo("우유");

			// 다시 받은 상세의 단위(원래 단위)로 보내면 저장되고 단위와 수량은 그대로다
			mockMvc.perform(json(as(me, patch(URL + "/" + id)),
							"{ \"name\": \"저지방 우유\", \"confirmedUnit\": \"%s\" }".formatted(original)))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.name").value("저지방 우유"))
					.andExpect(jsonPath("$.unit").value(original))
					.andExpect(jsonPath("$.amount").value(2));
		} finally {
			jdbcTemplate.update("UPDATE ingredient_catalog SET unit = ? WHERE name = '우유'", original);
			clearIngredientCatalogCache();
		}
	}

	// #607 리뷰: 수량만 바꿀 때도 화면이 본 단위를 보내면, 그 사이 다른 기기에서 이름이 바뀌어 단위가 달라졌을 때 거절된다
	@Test
	void 수량만_바꿀_때도_확인한_단위가_지금_단위와_다르면_거절한다() throws Exception {
		mockMvc.perform(json(as(me, post(URL)), createBody())).andExpect(status().isCreated());
		Long id = jdbcTemplate.queryForObject("SELECT id FROM ingredients", Long.class);
		String milkUnit = previewUnit("우유", "DAIRY_EGG");
		String scallionUnit = previewUnit("대파", "VEGETABLE");
		assertThat(scallionUnit).isNotEqualTo(milkUnit);
		// 다른 기기에서 이름을 대파로 바꿈
		mockMvc.perform(json(as(me, patch(URL + "/" + id)),
						"{ \"name\": \"대파\", \"categoryCode\": \"VEGETABLE\", \"confirmedUnit\": \"%s\" }"
								.formatted(scallionUnit)))
				.andExpect(jsonPath("$.unit").value(scallionUnit));

		mockMvc.perform(json(as(me, patch(URL + "/" + id)),
						"{ \"amount\": 3, \"confirmedUnit\": \"%s\" }".formatted(milkUnit)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors[0].field").value("confirmedUnit"));
		assertThat(jdbcTemplate.queryForObject("SELECT amount FROM ingredients WHERE id = ?", java.math.BigDecimal.class, id))
				.isEqualByComparingTo("2");
	}

	// #607 리뷰: 상세(API 13)는 수량을 고칠 수 있는지(사용·폐기 기록 없음)를 알려 준다. 화면이 단위가 바뀐 뒤 수량을 비울지 정할 때 쓴다
	@Test
	void 상세의_amountEditable은_사용_기록이_생기면_false다() throws Exception {
		mockMvc.perform(json(as(me, post(URL)), createBody()))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.amountEditable").value(true));
		Long id = jdbcTemplate.queryForObject("SELECT id FROM ingredients", Long.class);
		mockMvc.perform(as(me, get(URL + "/" + id))).andExpect(jsonPath("$.amountEditable").value(true));

		mockMvc.perform(json(as(me, post(URL + "/" + id + "/consume")), "{ \"type\": \"USED\", \"amount\": 1 }"))
				.andExpect(status().isOk());

		mockMvc.perform(as(me, get(URL + "/" + id))).andExpect(jsonPath("$.amountEditable").value(false));
	}

	private String previewUnitSource(String name, String categoryCode) throws Exception {
		return JsonPath.read(mockMvc.perform(as(me, get("/api/v1/user/ingredient-units")
						.param("name", name).param("categoryCode", categoryCode)))
				.andReturn().getResponse().getContentAsString(), "$.unitSource");
	}

	private String expenseUnit(Long ingredientId) {
		return jdbcTemplate.queryForObject("SELECT unit FROM manual_ingredient_expenses WHERE ingredient_id = ?",
				String.class, ingredientId);
	}

	// #642: 사전에 없어 기본값으로 정한 단위면 화면이 보낸 단위로 저장한다. 고친 단위는 기본값과 달라 unitFollowsName이 false다
	@Test
	void 추가에서_사전에_없는_재료는_확인한_단위로_저장한다() throws Exception {
		assertThat(previewUnitSource("트러플오일", "SEASONING")).isEqualTo("DEFAULT");
		String body = """
				{ "name": "트러플오일", "categoryCode": "SEASONING", "storage": "FRIDGE", "expirationDate": "2026-03-12",
				  "amount": 250, "price": 9000, "confirmedUnit": "ML" }
				""";
		mockMvc.perform(json(as(me, post(URL)), body))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.unit").value("ML"))
				.andExpect(jsonPath("$.amount").value(250))
				.andExpect(jsonPath("$.unitFollowsName").value(false));
		Long id = jdbcTemplate.queryForObject("SELECT id FROM ingredients", Long.class);
		assertThat(expenseUnit(id)).isEqualTo("ML");
	}

	// #642: 계란처럼 사전 단위가 원래 개(EA)인 재료는 기본값과 단위가 같아도 고칠 수 없다
	@Test
	void 추가에서_사전에서_찾은_단위는_다른_단위를_보내면_지금처럼_거절한다() throws Exception {
		assertThat(previewUnitSource("계란", "DAIRY_EGG")).isEqualTo("CATALOG");
		String other = otherUnit(previewUnit("계란", "DAIRY_EGG"));
		mockMvc.perform(json(as(me, post(URL)), createBodyWithConfirmedUnit("계란", "DAIRY_EGG", other)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors[0].field").value("confirmedUnit"));
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM ingredients", Long.class)).isZero();
	}

	// #642: 단위를 고르는 것은 처음 넣을 때(재료 추가·영수증)뿐이다. 수정은 이미 쌓인 기록·지출·장바구니 연결이
	// 옛 단위로 남아 있어, 사전에 없는 재료라도 다른 단위를 보내면 #607처럼 confirmedUnit으로 거절한다
	@Test
	void 수정에서는_사전에_없는_재료도_다른_단위를_보내면_거절한다() throws Exception {
		mockMvc.perform(json(as(me, post(URL)), createBody("트러플오일", "SEASONING")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.unit").value("EA"));
		Long id = jdbcTemplate.queryForObject("SELECT id FROM ingredients", Long.class);

		mockMvc.perform(json(as(me, patch(URL + "/" + id)), "{ \"amount\": 250, \"confirmedUnit\": \"ML\" }"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
				.andExpect(jsonPath("$.fieldErrors[0].field").value("confirmedUnit"));
		Map<String, Object> row = jdbcTemplate.queryForMap("SELECT unit, amount FROM ingredients WHERE id = ?", id);
		assertThat(row.get("unit")).isEqualTo("EA");
		assertThat((java.math.BigDecimal) row.get("amount")).isEqualByComparingTo("2");
		assertThat(expenseUnit(id)).isEqualTo("EA");
	}

	// #642: 추가에서 고른 단위는 기본값 EA와 달라 unitFollowsName이 false라, 사전 재료 이름으로 바꿔도 단위가 그대로다(#233과 같은 규칙).
	// 사전 단위가 ML이 아닌 품목(낫토 PACK)으로 본다. 우유는 #608에서 ML이 된다
	@Test
	void 추가에서_고른_단위는_이후_이름을_바꿔도_유지한다() throws Exception {
		String body = """
				{ "name": "트러플오일", "categoryCode": "SEASONING", "storage": "FRIDGE", "expirationDate": "2026-03-12",
				  "amount": 250, "confirmedUnit": "ML" }
				""";
		mockMvc.perform(json(as(me, post(URL)), body)).andExpect(status().isCreated());
		Long id = jdbcTemplate.queryForObject("SELECT id FROM ingredients", Long.class);
		assertThat(previewUnit("낫토", "BEAN_TOFU")).isNotEqualTo("ML");

		mockMvc.perform(json(as(me, patch(URL + "/" + id)),
						"{ \"name\": \"낫토\", \"categoryCode\": \"BEAN_TOFU\", \"confirmedUnit\": \"ML\" }"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("낫토"))
				.andExpect(jsonPath("$.unit").value("ML"))
				.andExpect(jsonPath("$.amount").value(250));
	}

	// #642: 사전 재료를 사전에 없는 이름으로 바꾸면 서버가 기본값 EA로 정한다. 수정이라 다른 단위는 고를 수 없다
	@Test
	void 수정에서_사전에_없는_이름으로_바꾸면_기본값_EA로_정하고_다른_단위는_거절한다() throws Exception {
		mockMvc.perform(json(as(me, post(URL)), createBody())).andExpect(status().isCreated());
		Long id = jdbcTemplate.queryForObject("SELECT id FROM ingredients", Long.class);

		mockMvc.perform(json(as(me, patch(URL + "/" + id)),
						"{ \"name\": \"트러플오일\", \"categoryCode\": \"SEASONING\", \"amount\": 100, \"confirmedUnit\": \"G\" }"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors[0].field").value("confirmedUnit"));
		assertThat(jdbcTemplate.queryForObject("SELECT name FROM ingredients WHERE id = ?", String.class, id))
				.isEqualTo("우유");

		mockMvc.perform(json(as(me, patch(URL + "/" + id)),
						"{ \"name\": \"트러플오일\", \"categoryCode\": \"SEASONING\", \"confirmedUnit\": \"EA\" }"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.unit").value("EA"))
				.andExpect(jsonPath("$.amount").value(2));
	}

	// #642: 사전 재료는 수정에서도 다른 단위를 보내면 지금처럼 거절한다(이름을 바꾸지 않을 때)
	@Test
	void 수정에서_사전_재료의_단위는_바꿀_수_없다() throws Exception {
		mockMvc.perform(json(as(me, post(URL)), createBody())).andExpect(status().isCreated());
		Long id = jdbcTemplate.queryForObject("SELECT id FROM ingredients", Long.class);
		String milkUnit = previewUnit("우유", "DAIRY_EGG");
		mockMvc.perform(json(as(me, patch(URL + "/" + id)),
						"{ \"amount\": 5, \"confirmedUnit\": \"%s\" }".formatted(otherUnit(milkUnit))))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors[0].field").value("confirmedUnit"));
		assertThat(jdbcTemplate.queryForObject("SELECT unit FROM ingredients WHERE id = ?", String.class, id))
				.isEqualTo(milkUnit);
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
				{ "name": "  두유  ", "categoryCode": "BEAN_TOFU", "expirationDate": "2026-03-20", "confirmedUnit": "EA" }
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

		// 사용한 기록이 있으면 지금 남은 양(3)보다 크게 고칠 수 없다(#609)
		mockMvc.perform(json(as(me, post(URL + "/" + id + "/consume")), "{ \"type\": \"USED\", \"amount\": 1 }"))
				.andExpect(status().isOk());
		mockMvc.perform(json(as(me, patch(URL + "/" + id)), "{ \"amount\": 9 }"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
				.andExpect(jsonPath("$.fieldErrors[0].field").value("amount"));

		mockMvc.perform(json(as(me, patch(URL + "/" + id)), "{ \"amount\": 0 }"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors[?(@.field == 'amount')]").exists());
	}

	// #609: 사용·폐기 기록이 있는 재료는 남은 양만 줄인다. 처음 등록량·지난 기록·직접 등록 지출은 그대로다
	@Test
	void 기록이_있는_재료는_남은_양만_줄이고_처음_양과_기록과_지출은_그대로다() throws Exception {
		mockMvc.perform(json(as(me, post(URL)), createBody())).andExpect(status().isCreated());
		Long id = jdbcTemplate.queryForObject("SELECT id FROM ingredients", Long.class);
		mockMvc.perform(json(as(me, post(URL + "/" + id + "/consume")), "{ \"type\": \"DISCARDED\", \"amount\": 0.5 }"))
				.andExpect(status().isOk());

		mockMvc.perform(json(as(me, patch(URL + "/" + id)), "{ \"amount\": 1 }"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.amount").value(1))
				.andExpect(jsonPath("$.amountEditable").value(false));

		Map<String, Object> row = jdbcTemplate.queryForMap(
				"SELECT amount, initial_amount FROM ingredients WHERE id = ?", id);
		assertThat((java.math.BigDecimal) row.get("amount")).isEqualByComparingTo("1");
		assertThat((java.math.BigDecimal) row.get("initial_amount")).isEqualByComparingTo("2");
		assertThat(jdbcTemplate.queryForList("SELECT amount FROM ingredient_logs WHERE ingredient_id = ?",
				java.math.BigDecimal.class, id)).singleElement()
				.satisfies(amount -> assertThat(amount).isEqualByComparingTo("0.5"));
		assertThat(jdbcTemplate.queryForObject("SELECT amount FROM manual_ingredient_expenses WHERE ingredient_id = ?",
				java.math.BigDecimal.class, id)).isEqualByComparingTo("2");
	}

	@Test
	void 기록이_있는_재료는_지금_남은_양보다_크게_고치면_fieldErrors_amount로_거절하고_같으면_그대로다() throws Exception {
		mockMvc.perform(json(as(me, post(URL)), createBody())).andExpect(status().isCreated());
		Long id = jdbcTemplate.queryForObject("SELECT id FROM ingredients", Long.class);
		mockMvc.perform(json(as(me, post(URL + "/" + id + "/consume")), "{ \"type\": \"USED\", \"amount\": 0.5 }"))
				.andExpect(status().isOk());

		// 처음 등록량(2)까지도 늘릴 수 없다. 늘리면 누적 사용·폐기량이 처음 등록량을 넘을 수 있다.
		// 이름을 함께 고치므로 화면이 보여 준 지금 단위(confirmedUnit)를 보낸다(#608)
		mockMvc.perform(json(as(me, patch(URL + "/" + id)), "{ \"amount\": 2, \"name\": \"저지방 우유\", \"confirmedUnit\": \"%s\" }"
				.formatted(shownUnit("우유", "DAIRY_EGG"))))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
				.andExpect(jsonPath("$.fieldErrors.length()").value(1))
				.andExpect(jsonPath("$.fieldErrors[0].field").value("amount"))
				.andExpect(jsonPath("$.fieldErrors[0].message").value(
						"사용하거나 폐기한 기록이 있는 재료는 남은 양을 지금보다 줄이는 것만 할 수 있습니다. 새로 산 재료는 새로 추가해 주세요."));
		// 함께 보낸 이름도 바뀌지 않는다
		assertThat(jdbcTemplate.queryForObject("SELECT name FROM ingredients WHERE id = ?", String.class, id))
				.isEqualTo("우유");

		mockMvc.perform(json(as(me, patch(URL + "/" + id)), "{ \"amount\": 1.5 }"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.amount").value(1.5));
		assertThat(jdbcTemplate.queryForObject("SELECT initial_amount FROM ingredients WHERE id = ?",
				java.math.BigDecimal.class, id)).isEqualByComparingTo("2");
	}

	@Test
	void 수량을_0으로_고치면_사용_폐기로_안내한다() throws Exception {
		Long id = createMilk(me);
		mockMvc.perform(json(as(me, patch(URL + "/" + id)), "{ \"amount\": 0 }"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors[0].field").value("amount"))
				.andExpect(jsonPath("$.fieldErrors[0].message").value("수량은 0보다 커야 합니다. 다 쓰거나 버렸다면 사용·폐기로 기록해 주세요."));
	}

	// 기록이 없는 재료는 지금처럼 남은 양과 처음 등록량, 직접 등록 지출을 함께 고친다(입력 실수 정정)
	@Test
	void 기록이_없는_재료는_처음_양과_지출도_함께_고친다() throws Exception {
		mockMvc.perform(json(as(me, post(URL)), createBody())).andExpect(status().isCreated());
		Long id = jdbcTemplate.queryForObject("SELECT id FROM ingredients", Long.class);

		mockMvc.perform(json(as(me, patch(URL + "/" + id)), "{ \"amount\": 5 }"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.amount").value(5))
				.andExpect(jsonPath("$.amountEditable").value(true));
		assertThat(jdbcTemplate.queryForObject("SELECT initial_amount FROM ingredients WHERE id = ?",
				java.math.BigDecimal.class, id)).isEqualByComparingTo("5");
		assertThat(jdbcTemplate.queryForObject("SELECT amount FROM manual_ingredient_expenses WHERE ingredient_id = ?",
				java.math.BigDecimal.class, id)).isEqualByComparingTo("5");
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
		// 같은 소비기한이면 목록에서 한 줄로 묶이므로(#614) 두 번째 우유의 소비기한을 하루 미뤄 따로 보이게 한다.
		jdbcTemplate.update("UPDATE ingredients SET expiration_date = expiration_date + 1 WHERE id <> ?", first);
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

		mockMvc.perform(json(as(me, patch(URL + "/" + id)),
						"{ \"name\": \"달걀\", \"confirmedUnit\": \"%s\" }".formatted(shownUnit("달걀", "DAIRY_EGG"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.imageUrl").value("/images/ingredients/egg.webp"));
		mockMvc.perform(as(me, get(URL + "/" + id)))
				.andExpect(jsonPath("$.imageUrl").value("/images/ingredients/egg.webp"));

		mockMvc.perform(json(as(me, patch(URL + "/" + id)),
						"{ \"name\": \"사전에없는재료\", \"confirmedUnit\": \"%s\" }".formatted(shownUnit("사전에없는재료", "DAIRY_EGG"))))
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
