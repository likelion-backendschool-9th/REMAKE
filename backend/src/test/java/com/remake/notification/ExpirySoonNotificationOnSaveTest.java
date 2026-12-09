package com.remake.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.ingredient.application.port.in.RegisterCartIngredientsUseCase;
import com.remake.ingredient.application.port.in.RegisterIngredientCommand;
import com.remake.ingredient.application.port.in.RegisterIngredientUseCase;
import com.remake.ingredient.application.port.in.SeedIngredientsUseCase;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.StorageLocation;
import com.remake.notification.application.port.in.RunExpiryNotificationBatchUseCase;
import com.remake.support.IntegrationTestSupport;

// #621: 재료 등록·소비기한 변경 직후 임박(D-3~D-DAY) 알림을 바로 만든다. 테스트 시계는 2026-03-04 10:00(9시 배치 뒤)
class ExpirySoonNotificationOnSaveTest extends IntegrationTestSupport {

	private static final String URL = "/api/v1/user/ingredients";
	private static final LocalDate TODAY = LocalDate.of(2026, 3, 4);

	@Autowired
	RunExpiryNotificationBatchUseCase batch;

	@Autowired
	RegisterIngredientUseCase registerIngredientUseCase;

	@Autowired
	RegisterCartIngredientsUseCase registerCartIngredientsUseCase;

	@Autowired
	SeedIngredientsUseCase seedIngredientsUseCase;

	private Long me;

	@BeforeEach
	void setUp() {
		me = createUser();
	}

	@Test
	void 아홉시_뒤에_D_1_재료를_추가하면_임박_알림이_바로_한_건_생기고_이벤트도_남는다() throws Exception {
		Long id = add("두부", "BEAN_TOFU", TODAY.plusDays(1));
		awaitEventWrites();

		assertThat(expirySoon(me)).containsExactly(id);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT message FROM notifications WHERE ingredient_id = ?", String.class, id)).contains("두부");
		List<Map<String, Object>> sent = sentEvents(me);
		assertThat(sent).hasSize(1);
		assertThat(sent.getFirst())
				.containsEntry("notification_type", "expiry_soon")
				.containsEntry("batch_count", "1")
				.containsEntry("is_seed", false);
	}

	@Test
	void D_DAY와_D_3은_만들고_D_4와_지난_재료는_만들지_않는다() throws Exception {
		Long dDay = add("사과", "FRUIT", TODAY);
		Long d3 = add("배", "FRUIT", TODAY.plusDays(3));
		add("귤", "FRUIT", TODAY.plusDays(4));
		add("포도", "FRUIT", TODAY.minusDays(1));

		assertThat(expirySoon(me)).containsExactlyInAnyOrder(dDay, d3);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = 'EXPIRED'", Integer.class, me)).isZero();
	}

	@Test
	void 예전에_알림을_끈_값이_남은_회원도_만든다() throws Exception {
		// 알림 받기 설정을 없앴다(PR #702 리뷰). 남아 있는 false 값은 읽지 않는다
		jdbcTemplate.update("UPDATE users SET notification_enabled = false WHERE id = ?", me);

		Long id = add("두부", "BEAN_TOFU", TODAY.plusDays(1));
		awaitEventWrites();

		assertThat(expirySoon(me)).containsExactly(id);
		assertThat(sentEvents(me)).hasSize(1);
	}

	@Test
	void 같은_날_기한을_다시_바꾸거나_배치가_돌아도_늘지_않고_다음_날_배치가_한_건_만든다() throws Exception {
		Long id = add("두부", "BEAN_TOFU", TODAY.plusDays(1));

		patchBody(id, "{ \"expirationDate\": \"%s\" }".formatted(TODAY.plusDays(2))).andExpect(status().isOk());
		batch.runExpiryNotificationBatch();
		assertThat(expirySoon(me)).containsExactly(id);

		clock.advance(Duration.ofDays(1));
		batch.runExpiryNotificationBatch();
		awaitEventWrites();

		assertThat(expirySoon(me)).containsExactly(id, id);
		assertThat(sentEvents(me)).hasSize(2);
	}

	@Test
	void 오늘_배치가_이미_만든_재료는_기한을_바꿔도_다시_만들지_않는다() throws Exception {
		Long id = createIngredient(me, "FRUIT", "사과", TODAY.plusDays(2));
		batch.runExpiryNotificationBatch();

		patchBody(id, "{ \"expirationDate\": \"%s\" }".formatted(TODAY.plusDays(1))).andExpect(status().isOk());

		assertThat(expirySoon(me)).containsExactly(id);
	}

	@Test
	void 수정은_소비기한을_임박으로_바꿀_때만_만든다() throws Exception {
		Long id = add("두부", "BEAN_TOFU", TODAY.plusDays(10));

		patchBody(id, "{ \"storage\": \"FREEZER\" }").andExpect(status().isOk());
		assertThat(expirySoon(me)).isEmpty();

		patchBody(id, "{ \"expirationDate\": \"%s\" }".formatted(TODAY.plusDays(5))).andExpect(status().isOk());
		assertThat(expirySoon(me)).isEmpty();

		patchBody(id, "{ \"expirationDate\": \"%s\" }".formatted(TODAY)).andExpect(status().isOk());
		assertThat(expirySoon(me)).containsExactly(id);
	}

	@Test
	void 여러_건_등록은_임박_재료마다_만들고_장바구니_이동도_같다() {
		List<Long> receipt = registerIngredientUseCase.registerIngredients(List.of(
				command("두부", IngredientCategoryCode.BEAN_TOFU, TODAY.plusDays(1), null),
				command("양파", IngredientCategoryCode.VEGETABLE, TODAY.plusDays(20), null)));
		List<Long> cart = registerCartIngredientsUseCase.registerCartIngredients(List.of(
				command("애호박", IngredientCategoryCode.VEGETABLE, TODAY.plusDays(3), IngredientUnit.EA)));

		assertThat(expirySoon(me)).containsExactlyInAnyOrder(receipt.getFirst(), cart.getFirst());
	}

	// #614: 냉장고 목록 한 줄(이름·카테고리·보관 위치·단위·소비기한이 같은 원본 묶음)에 임박 알림 하나, 재료 id는 묶음 대표(먼저 넣은 원본)
	@Test
	void 같은_묶음에_원본을_더_넣어도_임박_알림은_묶음_대표_한_건이다() throws Exception {
		Long first = add("두부", "BEAN_TOFU", TODAY.plusDays(1));
		add("두부", "BEAN_TOFU", TODAY.plusDays(1));
		List<Long> both = registerIngredientUseCase.registerIngredients(List.of(
				command("우유", IngredientCategoryCode.DAIRY_EGG, TODAY.plusDays(2), null),
				command("우유", IngredientCategoryCode.DAIRY_EGG, TODAY.plusDays(2), null)));
		awaitEventWrites();

		assertThat(expirySoon(me)).containsExactlyInAnyOrder(first, both.getFirst());
		assertThat(sentEvents(me)).hasSize(2);
	}

	@Test
	void 묶음의_소비기한을_임박으로_바꾸면_알림은_묶음_대표_한_건이다() throws Exception {
		Long first = createIngredient(me, "FRUIT", "사과", TODAY.plusDays(10));
		createIngredient(me, "FRUIT", "사과", TODAY.plusDays(10));
		createIngredient(me, "FRUIT", "사과", TODAY.plusDays(10));

		patchBody(first, "{ \"expirationDate\": \"%s\" }".formatted(TODAY.plusDays(1))).andExpect(status().isOk());

		assertThat(expirySoon(me)).containsExactly(first);
	}

	@Test
	void 배치도_묶음마다_대표_재료로_한_건만_만든다() {
		Long apple = createIngredient(me, "FRUIT", "사과", TODAY.plusDays(2));
		createIngredient(me, "FRUIT", "사과", TODAY.plusDays(2));
		// 소비기한이 다르면 목록에서도 다른 줄이라 따로 만든다
		Long laterApple = createIngredient(me, "FRUIT", "사과", TODAY.plusDays(3));

		batch.runExpiryNotificationBatch();

		assertThat(expirySoon(me)).containsExactlyInAnyOrder(apple, laterApple);
	}

	@Test
	void 재료_저장이_롤백되면_알림을_만들지_않는다() {
		assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
			registerIngredientUseCase.registerIngredients(List.of(
					command("두부", IngredientCategoryCode.BEAN_TOFU, TODAY.plusDays(1), null)));
			throw new IllegalStateException("영수증 저장 실패");
		})).isInstanceOf(IllegalStateException.class);

		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM notifications WHERE user_id = ?", Integer.class, me)).isZero();
	}

	@Test
	void 커밋되기_전에는_만들지_않고_커밋된_뒤에_만든다() {
		transactionTemplate.executeWithoutResult(status -> {
			registerIngredientUseCase.registerIngredients(List.of(
					command("두부", IngredientCategoryCode.BEAN_TOFU, TODAY.plusDays(1), null)));
			assertThat(jdbcTemplate.queryForObject(
					"SELECT COUNT(*) FROM notifications WHERE user_id = ?", Integer.class, me)).isZero();
		});

		assertThat(expirySoon(me)).hasSize(1);
	}

	@Test
	void 테스트_계정_시드도_임박_재료_알림을_만들고_이벤트는_시드로_남긴다() {
		seedIngredientsUseCase.seedIngredients(List.of(
				command("두부", IngredientCategoryCode.BEAN_TOFU, TODAY.plusDays(1), null),
				command("달걀", IngredientCategoryCode.DAIRY_EGG, TODAY.plusDays(14), null)));
		awaitEventWrites();

		assertThat(expirySoon(me)).hasSize(1);
		assertThat(sentEvents(me)).singleElement()
				.satisfies(row -> assertThat(row).containsEntry("is_seed", true));
	}

	// #607과 함께: 화면 단위(confirmedUnit)가 달라 저장을 거절하면 알림·E66이 없고, 다시 확인해 저장하면 각각 한 건이다
	@Test
	void 추가가_단위_확인으로_거절되면_알림이_없고_다시_저장하면_한_건이다() throws Exception {
		String unit = previewUnit("두부", "BEAN_TOFU");
		mockMvc.perform(as(post(URL)).contentType(MediaType.APPLICATION_JSON)
						.content(addBody("두부", "BEAN_TOFU", TODAY.plusDays(1), otherUnit(unit))))
				.andExpect(status().isBadRequest());
		awaitEventWrites();
		assertThat(expirySoon(me)).isEmpty();
		assertThat(sentEvents(me)).isEmpty();

		String response = mockMvc.perform(as(post(URL)).contentType(MediaType.APPLICATION_JSON)
						.content(addBody("두부", "BEAN_TOFU", TODAY.plusDays(1), unit)))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		awaitEventWrites();
		assertThat(expirySoon(me)).containsExactly(((Number) JsonPath.read(response, "$.id")).longValue());
		assertThat(sentEvents(me)).hasSize(1);
	}

	@Test
	void 수정이_단위_확인으로_거절되면_알림이_없고_다시_저장하면_한_건이다() throws Exception {
		Long id = add("두부", "BEAN_TOFU", TODAY.plusDays(10));
		String scallionUnit = previewUnit("대파", "VEGETABLE");
		String body = "{ \"name\": \"대파\", \"categoryCode\": \"VEGETABLE\", \"expirationDate\": \"%s\", \"confirmedUnit\": \"%s\" }";

		patchBody(id, body.formatted(TODAY.plusDays(1), otherUnit(scallionUnit))).andExpect(status().isBadRequest());
		awaitEventWrites();
		assertThat(expirySoon(me)).isEmpty();
		assertThat(sentEvents(me)).isEmpty();

		patchBody(id, body.formatted(TODAY.plusDays(1), scallionUnit)).andExpect(status().isOk());
		awaitEventWrites();
		assertThat(expirySoon(me)).containsExactly(id);
		assertThat(sentEvents(me)).hasSize(1);
	}

	private String addBody(String name, String categoryCode, LocalDate expirationDate, String confirmedUnit) {
		return """
				{ "name": "%s", "categoryCode": "%s", "storage": "FRIDGE", "expirationDate": "%s", "amount": 1,
				  "confirmedUnit": "%s" }
				""".formatted(name, categoryCode, expirationDate, confirmedUnit);
	}

	private String previewUnit(String name, String categoryCode) throws Exception {
		return JsonPath.read(mockMvc.perform(as(get("/api/v1/user/ingredient-units"))
						.param("name", name).param("categoryCode", categoryCode))
				.andReturn().getResponse().getContentAsString(), "$.unit");
	}

	// 사전 단위와 반드시 다른 단위(사전 값이 바뀌어도 맞게 고정값을 쓰지 않는다)
	private static String otherUnit(String unit) {
		return "G".equals(unit) ? "ML" : "G";
	}

	// 재료 추가는 화면 단위(confirmedUnit)가 필수라(#608) 화면처럼 API 14로 받은 단위를 함께 보낸다
	private Long add(String name, String categoryCode, LocalDate expirationDate) throws Exception {
		String body = addBody(name, categoryCode, expirationDate, previewUnit(name, categoryCode));
		String response = mockMvc.perform(as(post(URL)).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(response, "$.id")).longValue();
	}

	private org.springframework.test.web.servlet.ResultActions patchBody(Long id, String body) throws Exception {
		return mockMvc.perform(as(patch(URL + "/" + id)).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder builder) {
		return builder.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, me);
	}

	private RegisterIngredientCommand command(String name, IngredientCategoryCode category, LocalDate expirationDate,
			IngredientUnit unit) {
		return new RegisterIngredientCommand(me, name, category, StorageLocation.FRIDGE, expirationDate, null,
				BigDecimal.ONE, unit, null, null);
	}

	private List<Long> expirySoon(Long userId) {
		return jdbcTemplate.queryForList(
				"SELECT ingredient_id FROM notifications WHERE user_id = ? AND type = 'EXPIRY_SOON' ORDER BY id",
				Long.class, userId);
	}

	private List<Map<String, Object>> sentEvents(Long userId) {
		return jdbcTemplate.queryForList("""
				SELECT properties ->> 'notification_type' AS notification_type,
				       properties ->> 'batch_count' AS batch_count,
				       is_seed
				FROM events
				WHERE event_name = 'notification_sent' AND user_id = ?
				ORDER BY id
				""", userId);
	}
}
