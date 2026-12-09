package com.remake.mealplan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.remake.cart.application.port.in.CartDeductionCommand;
import com.remake.cart.application.port.in.DeductCartItemsUseCase;
import com.remake.cart.application.port.in.UpdateCartItemUseCase;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.mealplan.application.port.out.MealStepsAiPort.MealSteps;
import com.remake.mealplan.application.port.out.MealStepsAiPort.MealStepsRequest;
import com.remake.mealplan.application.port.out.MealStepsAiPort.Slot;
import com.remake.mealplan.domain.MealType;
import com.remake.mealplan.domain.SlotIngredient;
import com.remake.recipe.domain.RecipeUnit;
import com.remake.support.IntegrationTestSupport;
import com.remake.support.MutableClock;
import com.remake.user.domain.AllergenCode;

/**
 * API 42 식단 칸 레시피 교체. 기본 시각 2026-03-04 10:00(서울). 일반 회원 하루 레시피 횟수 2회.
 *
 * <p>요리는 실제 요리 목록(dishes.json)으로 고르고 조리법 AI만 가짜다(#707). 식단표는 다이어트 2인분이고, 냉장고가 오징어 하나면
 * 다이어트 저녁 후보는 오징어덮밥(쌀·오징어·고추장 + 양파·양배추·당근)과 오징어볶음(오징어 + 양파·양배추·당근) 둘뿐이다.
 * 그래서 지금 요리가 오징어볶음인 저녁 칸을 바꾸면 늘 오징어덮밥이 나온다(오징어 1인분 100g × 2인분 = 200g).
 */
class MealSlotReplaceApiTest extends IntegrationTestSupport {

	private static final LocalDate TODAY = LocalDate.of(2026, 3, 4);
	/** 지금 요리. 오징어 냉장고의 다이어트 저녁 후보 둘 중 하나라 바꾸면 다른 하나(NEW_TITLE)가 나온다. */
	private static final String OLD_TITLE = "오징어볶음";
	private static final String NEW_TITLE = "오징어덮밥";

	@Autowired
	private UpdateCartItemUseCase updateCart;
	@Autowired
	private DeductCartItemsUseCase deductCart;

	private Long me;
	private Long planId;
	/** 냉장고 오징어 500g(기한 넉넉함) */
	private Long squid;

	@BeforeEach
	void setUp() {
		me = createUser();
		planId = plan(me, "DIET", 2);
		squid = fridge(me, "오징어", "SEAFOOD", 500, "G", TODAY.plusDays(30));
	}

	// ---- 요청·준비 ----

	private ResultActions replace(Long userId, Long slotId) throws Exception {
		return mockMvc.perform(post("/api/v1/user/meal-plan-slots/{slotId}/replace", slotId)
				.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId));
	}

	private Long plan(Long userId, String purpose, int servings) {
		LocalDateTime now = LocalDateTime.now(clock);
		return jdbcTemplate.queryForObject("""
				INSERT INTO meal_plans (user_id, start_date, purpose, meal_types, servings, generated_days, status,
				                        created_at, updated_at)
				VALUES (?, ?, ?, 'LUNCH,DINNER', ?, 5, 'COMPLETED', ?, ?)
				RETURNING id
				""", Long.class, userId, TODAY.minusDays(1), purpose, servings, now, now);
	}

	private Long fridge(Long userId, String name, String categoryCode, int amount, String unit,
			LocalDate expirationDate) {
		LocalDateTime now = LocalDateTime.now(clock);
		return jdbcTemplate.queryForObject("""
				INSERT INTO ingredients (user_id, category_id, name, storage, expiration_date, amount, initial_amount,
				                         unit, price, created_at, updated_at)
				VALUES (?, ?, ?, 'FRIDGE', ?, ?, ?, ?, NULL, ?, ?)
				RETURNING id
				""", Long.class, userId, categoryId(categoryCode), name, expirationDate, amount, amount, unit, now, now);
	}

	/** 식단표 레시피 하나. 냉장고 재료 fridgeId를 grams만큼 쓴다(fridgeId가 null이면 재료 줄 없음). 재료 줄 이름은 냉장고 이름. */
	private Long recipe(Long userId, String title, Long fridgeId, int grams) {
		LocalDateTime now = LocalDateTime.now(clock);
		Long recipeId = jdbcTemplate.queryForObject("""
				INSERT INTO recipes (user_id, source, title, servings, cook_minutes, created_at)
				VALUES (?, 'MEAL_PLAN', ?, 2, 10, ?)
				RETURNING id
				""", Long.class, userId, title, now);
		if (fridgeId != null) {
			jdbcTemplate.update("""
					INSERT INTO recipe_ingredients (recipe_id, ingredient_id, name, amount, unit, sort_order, created_at)
					SELECT ?, id, name, ?, 'G', 0, ? FROM ingredients WHERE id = ?
					""", recipeId, grams, now, fridgeId);
		}
		return recipeId;
	}

	private Long slot(Long mealPlanId, Long recipeId, LocalDate date, String mealType, boolean cooked) {
		LocalDateTime now = LocalDateTime.now(clock);
		return jdbcTemplate.queryForObject("""
				INSERT INTO meal_plan_slots (meal_plan_id, slot_date, meal_type, recipe_id, cooked_at, created_at,
				                             updated_at)
				VALUES (?, ?, ?, ?, ?, ?, ?)
				RETURNING id
				""", Long.class, mealPlanId, date, mealType, recipeId, cooked ? now : null, now, now);
	}

	/** 내 식단표의 칸. 레시피는 냉장고 오징어 grams를 쓴다. */
	private Long slot(LocalDate date, String mealType, String title, int grams) {
		return slot(planId, recipe(me, title, squid, grams), date, mealType, false);
	}

	/** 바꿀 칸: 내일 저녁 오징어볶음(오징어 100g). */
	private Long target() {
		return slot(TODAY.plusDays(1), "DINNER", OLD_TITLE, 100);
	}

	/** 조리법 AI 가짜: 요청한 칸에 단계 2개·팁과 간장 1큰술. */
	private void aiWritesSteps() {
		given(mealPlanAiAdapter.writeSlot(any())).willAnswer(invocation -> steps(invocation.getArgument(0), soySauce()));
	}

	private static MealSteps steps(MealStepsRequest request, SlotIngredient... seasonings) {
		Slot slot = request.slots().getFirst();
		return new MealSteps(slot.date(), slot.mealType(), "밥과 곁들인다.",
				List.of("재료를 손질한다.", "간을 맞춰 익힌다."), List.of(seasonings));
	}

	private static SlotIngredient soySauce() {
		return new SlotIngredient(null, "간장", BigDecimal.ONE, RecipeUnit.TBSP);
	}

	private Map<String, Object> slotRow(Long slotId) {
		return jdbcTemplate.queryForMap("SELECT recipe_id, cooked_at FROM meal_plan_slots WHERE id = ?", slotId);
	}

	private String slotTitle(Long slotId) {
		return jdbcTemplate.queryForObject("""
				SELECT r.title FROM meal_plan_slots s JOIN recipes r ON r.id = s.recipe_id WHERE s.id = ?
				""", String.class, slotId);
	}

	/** 칸 레시피의 재료 줄(이름·냉장고 id·양, 순서대로). */
	private List<Map<String, Object>> slotLines(Long slotId) {
		return jdbcTemplate.queryForList("""
				SELECT i.name, i.ingredient_id, i.amount, i.unit FROM meal_plan_slots s
				JOIN recipe_ingredients i ON i.recipe_id = s.recipe_id WHERE s.id = ? ORDER BY i.sort_order
				""", slotId);
	}

	private int count(String sql, Object... args) {
		return jdbcTemplate.queryForObject(sql, Integer.class, args);
	}

	private int recipeUsage() {
		return count("SELECT COUNT(*) FROM usage_logs WHERE user_id = ? AND type = 'RECIPE'", me);
	}

	private void useRecipeQuota(int times) {
		for (int i = 0; i < times; i++) {
			jdbcTemplate.update("INSERT INTO usage_logs (user_id, type, created_at) VALUES (?, 'RECIPE', ?)", me,
					LocalDateTime.now(clock));
		}
	}

	private List<Map<String, Object>> events(String eventName) {
		awaitEventWrites();
		return jdbcTemplate.queryForList("""
				SELECT properties->>'meal_type' AS meal_type, properties->>'date_relation' AS date_relation,
				       properties->>'remaining_quota' AS remaining_quota, properties->>'error_code' AS error_code,
				       properties->>'duration_ms' IS NOT NULL AS has_duration
				FROM events WHERE event_name = ? AND user_id = ?
				""", eventName, me);
	}

	/** 장바구니 행 하나(식단표에서 담은 것). updated_at은 created_at과 같다(손대지 않은 행). */
	private Long cartItem(Long userId, Long recipeId, Long slotId, String name, int amount, String unit) {
		return cartItem(userId, recipeId, slotId, name, amount, unit, false);
	}

	/** edited면 담은 뒤 수량을 고친 행(updated_at이 created_at보다 뒤). */
	private Long cartItem(Long userId, Long recipeId, Long slotId, String name, int amount, String unit,
			boolean edited) {
		LocalDateTime now = LocalDateTime.now(clock);
		return jdbcTemplate.queryForObject("""
				INSERT INTO cart_items (user_id, recipe_id, meal_plan_slot_id, category_id, name, amount, unit,
				                        created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
				RETURNING id
				""", Long.class, userId, recipeId, slotId, categoryId("SEASONING"), name, amount, unit, now,
				edited ? now.plusMinutes(5) : now);
	}

	/** 장바구니 행. 지워졌으면 null. */
	private Map<String, Object> cartRow(Long cartItemId) {
		List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
				SELECT recipe_id, meal_plan_slot_id, amount, created_at = updated_at AS untouched
				FROM cart_items WHERE id = ?
				""", cartItemId);
		return rows.isEmpty() ? null : rows.getFirst();
	}

	/** 그 레시피로 담은 장바구니 행(이름·단위·양·칸, 이름순). */
	private List<Map<String, Object>> cartRowsOf(Long recipeId) {
		return jdbcTemplate.queryForList("""
				SELECT name, unit, amount, meal_plan_slot_id FROM cart_items WHERE recipe_id = ? ORDER BY name
				""", recipeId);
	}

	private MealStepsRequest capturedRequest() {
		ArgumentCaptor<MealStepsRequest> request = ArgumentCaptor.forClass(MealStepsRequest.class);
		verify(mealPlanAiAdapter).writeSlot(request.capture());
		return request.getValue();
	}

	private void exclude(AllergenCode code) {
		jdbcTemplate.update("INSERT INTO user_excluded_ingredients (user_id, allergen_code) VALUES (?, ?)", me,
				code.name());
	}

	// ---- 성공 ----

	@Test
	void 교체하면_지금_요리_말고_다른_요리를_골라_새_식단표_레시피로_바꾸고_하루_횟수를_1회_쓴다() throws Exception {
		Long target = target();
		Long oldRecipe = (Long) slotRow(target).get("recipe_id");
		aiWritesSteps();

		replace(me, target).andExpect(status().isOk())
				.andExpect(jsonPath("$.slotId").value(target))
				.andExpect(jsonPath("$.title").value(NEW_TITLE))
				// 재료 순서: 필수(쌀·오징어·고추장 약간) → 곁재료(양파·양배추·당근) → AI 양념(간장)
				.andExpect(jsonPath("$.ingredientSummary").value("쌀 · 오징어 · 고추장"))
				.andExpect(jsonPath("$.extraIngredientCount").value(4))
				// 냉장고에 없는 쌀·양파·양배추·당근·간장(#91)
				.andExpect(jsonPath("$.cartAddedCount").value(5));

		Long newRecipe = (Long) slotRow(target).get("recipe_id");
		assertThat(newRecipe).isNotEqualTo(oldRecipe);
		// 조리 시간은 요리 목록 값(Q4)
		assertThat(jdbcTemplate.queryForMap("SELECT source, servings, title, cook_minutes FROM recipes WHERE id = ?",
				newRecipe)).containsEntry("source", "MEAL_PLAN").containsEntry("servings", 2)
				.containsEntry("title", NEW_TITLE).containsEntry("cook_minutes", 20);
		// 오징어는 냉장고 줄에 2인분 200g으로 붙는다(1인분 표)
		assertThat(slotLines(target)).filteredOn(line -> squid.equals(line.get("ingredient_id")))
				.singleElement()
				.satisfies(line -> assertThat((BigDecimal) line.get("amount")).isEqualByComparingTo("200"));
		assertThat(jdbcTemplate.queryForList("SELECT content FROM recipe_steps WHERE recipe_id = ? ORDER BY step_no",
				String.class, newRecipe)).containsExactly("재료를 손질한다.", "간을 맞춰 익힌다.");
		// 바꾸기 전 레시피는 남는다
		assertThat(count("SELECT COUNT(*) FROM recipes WHERE id = ?", oldRecipe)).isEqualTo(1);
		assertThat(recipeUsage()).isEqualTo(1);
		assertThat(count("SELECT COUNT(*) FROM usage_logs WHERE user_id = ? AND type = 'MEAL_PLAN'", me)).isZero();
		assertThat(events("meal_slot_replaced")).singleElement().satisfies(event -> assertThat(event)
				.containsEntry("meal_type", "dinner").containsEntry("date_relation", "future")
				.containsEntry("remaining_quota", "1").containsEntry("has_duration", true));
	}

	@Test
	void 응답의_레시피_번호는_칸에_저장된_레시피다() throws Exception {
		Long target = slot(TODAY, "DINNER", OLD_TITLE, 100);
		aiWritesSteps();

		String body = replace(me, target).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

		Long recipeId = ((Number) JsonPath.read(body, "$.recipeId")).longValue();
		assertThat(slotRow(target).get("recipe_id")).isEqualTo(recipeId);
		assertThat(events("meal_slot_replaced")).singleElement()
				.satisfies(event -> assertThat(event).containsEntry("date_relation", "today"));
	}

	@Test
	void 오늘_요리한_칸을_교체하면_요리_완료_표시가_지워진다() throws Exception {
		Long cooked = slot(planId, recipe(me, OLD_TITLE, squid, 100), TODAY, "DINNER", true);
		aiWritesSteps();

		replace(me, cooked).andExpect(status().isOk());

		assertThat(slotRow(cooked).get("cooked_at")).isNull();
	}

	@Test
	void 조리법_AI에는_식단표의_목적_인원과_고른_요리_한_칸만_보낸다() throws Exception {
		Long target = target();
		fridge(me, "간장", "SEASONING", 500, "ML", TODAY.plusDays(90));
		aiWritesSteps();

		replace(me, target).andExpect(status().isOk());

		MealStepsRequest request = capturedRequest();
		assertThat(request.purpose().name()).isEqualTo("DIET");
		assertThat(request.servings()).isEqualTo(2);
		assertThat(request.startDate()).isEqualTo(TODAY.plusDays(1));
		assertThat(request.slots()).singleElement().satisfies(slot -> {
			assertThat(slot.date()).isEqualTo(TODAY.plusDays(1));
			assertThat(slot.mealType()).isEqualTo(MealType.DINNER);
			assertThat(slot.title()).isEqualTo(NEW_TITLE);
			assertThat(slot.minutes()).isEqualTo(20);
		});
		assertThat(request.avoid()).isEmpty();
		// 냉장고에 있는 기본 양념(지시문 3번)
		assertThat(request.pantry()).containsExactly("간장");
	}

	@Test
	void 같은_식단표의_다른_칸에_있는_요리는_다른_후보가_있으면_고르지_않는다() throws Exception {
		// 지금 요리는 후보가 아니고, 다른 칸에 오징어볶음이 있어 남은 후보 오징어덮밥을 고른다(S4)
		Long target = slot(TODAY.plusDays(1), "DINNER", "김치찌개", 100);
		slot(TODAY.plusDays(3), "LUNCH", OLD_TITLE, 100);
		aiWritesSteps();

		replace(me, target).andExpect(status().isOk()).andExpect(jsonPath("$.title").value(NEW_TITLE));
	}

	@Test
	void 이_칸이_쓰던_재료는_돌려받고_다른_칸이_쓰기로_한_양은_뺀다() throws Exception {
		// 오징어 500g: 이 칸 300g은 돌려받고, 다른 칸 300g은 빼고, 오늘 요리한 칸 40g은 이미 냉장고에서 뺐으므로 세지 않는다.
		// 남은 200g이 새 요리 2인분과 딱 맞는다(셋 중 하나라도 다르게 세면 모자라 422)
		Long target = slot(TODAY.plusDays(1), "DINNER", OLD_TITLE, 300);
		slot(TODAY.plusDays(2), "LUNCH", "오징어무침", 300);
		slot(planId, recipe(me, "오징어국", squid, 40), TODAY, "LUNCH", true);
		aiWritesSteps();

		replace(me, target).andExpect(status().isOk());

		assertThat(slotLines(target)).filteredOn(line -> squid.equals(line.get("ingredient_id")))
				.singleElement()
				.satisfies(line -> assertThat((BigDecimal) line.get("amount")).isEqualByComparingTo("200"));
	}

	@Test
	void 칸_날짜_전에_소비기한이_끝나는_재료는_쓰지_않는다() throws Exception {
		Long target = slot(TODAY.plusDays(3), "DINNER", OLD_TITLE, 100);
		// 기한이 더 빠른 오징어(칸 날짜 전날 끝남)는 건너뛰고 기한 넉넉한 오징어에 붙는다
		Long expiring = fridge(me, "오징어", "SEAFOOD", 1000, "G", TODAY.plusDays(2));
		aiWritesSteps();

		replace(me, target).andExpect(status().isOk());

		assertThat(slotLines(target)).extracting(line -> line.get("ingredient_id"))
				.contains(squid).doesNotContain(expiring);
	}

	// ---- 제외 재료(알레르기, #192 MEAL-11) ----

	@Test
	void 제외_재료에_해당하는_냉장고_재료는_쓰지_않고_조리법_AI에_쓰지_말_재료로_보낸다() throws Exception {
		Long target = target();
		Long egg = fridge(me, "계란", "DAIRY_EGG", 30, "EA", TODAY.plusDays(30));
		exclude(AllergenCode.EGG);
		aiWritesSteps();

		replace(me, target).andExpect(status().isOk());

		assertThat(slotLines(target)).extracting(line -> line.get("ingredient_id")).doesNotContain(egg);
		assertThat(capturedRequest().avoid()).contains("계란");
	}

	@Test
	void 조리법_AI가_알레르기_양념을_두_번_쓰면_AI_INVALID_RESPONSE이고_횟수는_그대로다() throws Exception {
		// 대두를 빼면 고추장이 든 오징어덮밥은 후보가 아니어서 오징어볶음을 고른다. AI가 간장을 쓰면 그 칸은 빠진 칸이다
		Long target = slot(TODAY.plusDays(1), "DINNER", "김치찌개", 100);
		exclude(AllergenCode.SOYBEAN);
		aiWritesSteps();

		replace(me, target).andExpect(status().isBadGateway())
				.andExpect(jsonPath("$.code").value("AI_INVALID_RESPONSE"));

		verify(mealPlanAiAdapter, times(2)).writeSlot(any());
		assertThat(recipeUsage()).isZero();
		assertThat(events("meal_slot_replace_failed")).singleElement()
				.satisfies(event -> assertThat(event).containsEntry("error_code", "AI_INVALID_RESPONSE"));
	}

	@Test
	void 조리법이_레시피_저장_한도를_두_번_넘으면_500이_아니라_AI_INVALID_RESPONSE이고_횟수는_그대로다() throws Exception {
		// 첫 답은 1001자 팁, 다시 부른 답은 정수 8자리 양념 양. 저장할 때 IllegalArgumentException이 나기 전에 빠진 칸으로 본다(#707 A3)
		Long target = target();
		given(mealPlanAiAdapter.writeSlot(any()))
				.willAnswer(invocation -> {
					Slot slot = ((MealStepsRequest) invocation.getArgument(0)).slots().getFirst();
					return new MealSteps(slot.date(), slot.mealType(), "가".repeat(1001), List.of("볶는다."),
							List.of(soySauce()));
				})
				.willAnswer(invocation -> steps(invocation.getArgument(0),
						new SlotIngredient(null, "간장", new BigDecimal("10000000"), RecipeUnit.TBSP)));

		replace(me, target).andExpect(status().isBadGateway())
				.andExpect(jsonPath("$.code").value("AI_INVALID_RESPONSE"));

		verify(mealPlanAiAdapter, times(2)).writeSlot(any());
		assertThat(slotTitle(target)).isEqualTo(OLD_TITLE);
		assertThat(recipeUsage()).isZero();
		assertThat(events("meal_slot_replace_failed")).singleElement()
				.satisfies(event -> assertThat(event).containsEntry("error_code", "AI_INVALID_RESPONSE"));
	}

	// ---- 거절 ----

	@Test
	void 지난_날짜의_칸은_바꿀_수_없다() throws Exception {
		Long yesterday = slot(TODAY.minusDays(1), "DINNER", OLD_TITLE, 100);

		replace(me, yesterday).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("PAST_DATE_NOT_ALLOWED"));

		verify(mealPlanAiAdapter, never()).writeSlot(any());
		assertThat(recipeUsage()).isZero();
	}

	@Test
	void 없거나_다른_사람의_칸은_SLOT_NOT_FOUND다() throws Exception {
		Long other = createUser();
		Long othersSlot = slot(plan(other, "BALANCED", 1), createRecipe(other), TODAY, "LUNCH", false);

		replace(me, othersSlot).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SLOT_NOT_FOUND"));
		replace(me, 999_999L).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SLOT_NOT_FOUND"));

		verify(mealPlanAiAdapter, never()).writeSlot(any());
	}

	@Test
	void 하루_횟수를_다_쓰면_AI를_부르지_않고_429와_quota_exceeded를_남긴다() throws Exception {
		Long target = slot(TODAY, "DINNER", OLD_TITLE, 100);
		Long oldRecipe = (Long) slotRow(target).get("recipe_id");
		useRecipeQuota(2);

		replace(me, target).andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("GENERATION_LIMIT_EXCEEDED"));

		verify(mealPlanAiAdapter, never()).writeSlot(any());
		assertThat(slotRow(target).get("recipe_id")).isEqualTo(oldRecipe);
		assertThat(recipeUsage()).isEqualTo(2);
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForMap("""
				SELECT properties->>'limit_feature' AS feature, properties->>'used_count' AS used
				FROM events WHERE event_name = 'quota_exceeded' AND user_id = ?
				""", me)).containsEntry("feature", "recipe").containsEntry("used", "2");
	}

	@Test
	void 쓸_수_있는_냉장고_재료가_없으면_AI를_부르지_않고_422다() throws Exception {
		Long target = target();
		// 생성 뒤 냉장고의 오징어를 다 써서 재료 행이 지워짐(레시피의 재료 id는 SET NULL)
		jdbcTemplate.update("DELETE FROM ingredients WHERE id = ?", squid);

		replace(me, target).andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("MEAL_PLAN_NO_INGREDIENTS"));

		verify(mealPlanAiAdapter, never()).writeSlot(any());
		assertThat(recipeUsage()).isZero();
		assertThat(events("meal_slot_replace_failed")).singleElement()
				.satisfies(event -> assertThat(event).containsEntry("error_code", "MEAL_PLAN_NO_INGREDIENTS"));
	}

	@Test
	void 다른_칸이_재료를_모두_가져갔으면_422다() throws Exception {
		// 이 칸 레시피는 냉장고 재료를 안 쓰고, 다른 칸이 오징어 500g을 모두 쓰기로 함
		Long target = slot(planId, recipe(me, "두부조림", null, 0), TODAY.plusDays(1), "DINNER", false);
		slot(TODAY.plusDays(2), "DINNER", "오징어무침", 500);

		replace(me, target).andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("MEAL_PLAN_NO_INGREDIENTS"));

		verify(mealPlanAiAdapter, never()).writeSlot(any());
	}

	@Test
	void 지금_요리밖에_고를_요리가_없으면_AI를_부르지_않고_422이고_횟수는_그대로다() throws Exception {
		// 냉장고가 갈치 하나면 다이어트 저녁 후보는 갈치조림뿐이다. 지금 요리는 다시 고르지 않는다(S4)
		jdbcTemplate.update("DELETE FROM ingredients WHERE id = ?", squid);
		Long cutlassfish = fridge(me, "갈치", "SEAFOOD", 500, "G", TODAY.plusDays(30));
		Long target = slot(planId, recipe(me, "갈치조림", cutlassfish, 200), TODAY.plusDays(1), "DINNER", false);

		replace(me, target).andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("MEAL_PLAN_NO_INGREDIENTS"));

		verify(mealPlanAiAdapter, never()).writeSlot(any());
		assertThat(recipeUsage()).isZero();
		assertThat(slotTitle(target)).isEqualTo("갈치조림");
		assertThat(events("meal_slot_replace_failed")).singleElement()
				.satisfies(event -> assertThat(event).containsEntry("error_code", "MEAL_PLAN_NO_INGREDIENTS"));
	}

	// ---- AI 실패 ----

	@Test
	void AI가_두_번_실패하면_기존_레시피와_횟수가_그대로다() throws Exception {
		Long target = slot(TODAY, "DINNER", OLD_TITLE, 100);
		Long oldRecipe = (Long) slotRow(target).get("recipe_id");
		given(mealPlanAiAdapter.writeSlot(any())).willThrow(new BusinessException(ErrorCode.AI_TIMEOUT));

		replace(me, target).andExpect(status().isGatewayTimeout()).andExpect(jsonPath("$.code").value("AI_TIMEOUT"));

		verify(mealPlanAiAdapter, times(2)).writeSlot(any());
		assertThat(slotRow(target).get("recipe_id")).isEqualTo(oldRecipe);
		assertThat(recipeUsage()).isZero();
		assertThat(count("SELECT COUNT(*) FROM recipes WHERE user_id = ?", me)).isEqualTo(1);
		assertThat(events("meal_slot_replace_failed")).singleElement().satisfies(event -> assertThat(event)
				.containsEntry("error_code", "AI_TIMEOUT").containsEntry("has_duration", true));
	}

	@Test
	void AI가_한_번_실패해도_다시_불러_성공하면_교체된다() throws Exception {
		Long target = slot(TODAY, "DINNER", OLD_TITLE, 100);
		given(mealPlanAiAdapter.writeSlot(any())).willThrow(new BusinessException(ErrorCode.AI_UPSTREAM_ERROR))
				.willAnswer(invocation -> steps(invocation.getArgument(0), soySauce()));

		replace(me, target).andExpect(status().isOk());

		verify(mealPlanAiAdapter, times(2)).writeSlot(any());
		assertThat(recipeUsage()).isEqualTo(1);
		assertThat(events("meal_slot_replace_failed")).isEmpty();
	}

	@Test
	void 단계가_없는_답이면_한_번_더_불러_단계가_있는_답으로_바꾼다() throws Exception {
		Long target = target();
		given(mealPlanAiAdapter.writeSlot(any()))
				.willAnswer(invocation -> {
					Slot slot = ((MealStepsRequest) invocation.getArgument(0)).slots().getFirst();
					return new MealSteps(slot.date(), slot.mealType(), "팁", List.of(), List.of(soySauce()));
				})
				.willAnswer(invocation -> steps(invocation.getArgument(0), soySauce()));

		replace(me, target).andExpect(status().isOk());

		verify(mealPlanAiAdapter, times(2)).writeSlot(any());
		assertThat(count("""
				SELECT COUNT(*) FROM meal_plan_slots s JOIN recipe_steps st ON st.recipe_id = s.recipe_id WHERE s.id = ?
				""", target)).isEqualTo(2);
	}

	@Test
	void 답이_다른_칸이면_한_번_더_부르고_또_그러면_AI_INVALID_RESPONSE이고_횟수는_그대로다() throws Exception {
		Long target = target();
		Long oldRecipe = (Long) slotRow(target).get("recipe_id");
		given(mealPlanAiAdapter.writeSlot(any())).willAnswer(invocation -> {
			Slot slot = ((MealStepsRequest) invocation.getArgument(0)).slots().getFirst();
			return new MealSteps(slot.date().plusDays(1), slot.mealType(), "팁", List.of("굽는다."), List.of());
		});

		replace(me, target).andExpect(status().isBadGateway())
				.andExpect(jsonPath("$.code").value("AI_INVALID_RESPONSE"));

		verify(mealPlanAiAdapter, times(2)).writeSlot(any());
		assertThat(slotRow(target).get("recipe_id")).isEqualTo(oldRecipe);
		assertThat(recipeUsage()).isZero();
	}

	@Test
	void AI를_기다리는_동안_칸이_지워지면_저장하지_않고_횟수도_쓰지_않는다() throws Exception {
		Long target = slot(TODAY, "DINNER", OLD_TITLE, 100);
		given(mealPlanAiAdapter.writeSlot(any())).willAnswer(invocation -> {
			jdbcTemplate.update("DELETE FROM meal_plan_slots WHERE id = ?", target);
			return steps(invocation.getArgument(0), soySauce());
		});

		replace(me, target).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SLOT_NOT_FOUND"));

		assertThat(recipeUsage()).isZero();
		assertThat(count("SELECT COUNT(*) FROM recipes WHERE user_id = ? AND title = ?", me, NEW_TITLE)).isZero();
		assertThat(events("meal_slot_replace_failed")).singleElement().satisfies(event -> assertThat(event)
				.containsEntry("error_code", "SLOT_NOT_FOUND").containsEntry("has_duration", true));
		assertThat(events("meal_slot_replaced")).isEmpty();
	}

	@Test
	void AI를_기다리는_동안_자정이_지나면_지난_칸이라_저장하지_않는다() throws Exception {
		Long target = slot(TODAY, "DINNER", OLD_TITLE, 100);
		given(mealPlanAiAdapter.writeSlot(any())).willAnswer(invocation -> {
			clock.setNow(TODAY.plusDays(1).atStartOfDay(MutableClock.ZONE));
			return steps(invocation.getArgument(0), soySauce());
		});

		replace(me, target).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("PAST_DATE_NOT_ALLOWED"));

		assertThat(recipeUsage()).isZero();
		assertThat(events("meal_slot_replace_failed")).singleElement().satisfies(event -> assertThat(event)
				.containsEntry("error_code", "PAST_DATE_NOT_ALLOWED").containsEntry("has_duration", true));
	}

	@Test
	void 저장하려는_칸을_다른_트랜잭션이_잠그고_지우면_끝날_때까지_기다린_뒤_SLOT_NOT_FOUND다() throws Exception {
		Long target = slot(TODAY, "DINNER", OLD_TITLE, 100);
		CountDownLatch locked = new CountDownLatch(1);
		List<CompletableFuture<Void>> deleting = new ArrayList<>();
		given(mealPlanAiAdapter.writeSlot(any())).willAnswer(invocation -> {
			// 덮어쓰기 완성(MealPlanResultWriter.complete)처럼 다른 트랜잭션이 칸을 잠근 채, 교체가 저장을 시작한 뒤에 지우고 커밋한다
			deleting.add(CompletableFuture.runAsync(() -> transactionTemplate.executeWithoutResult(status -> {
				jdbcTemplate.queryForObject("SELECT id FROM meal_plan_slots WHERE id = ? FOR UPDATE", Long.class, target);
				locked.countDown();
				pause(Duration.ofMillis(500));
				jdbcTemplate.update("DELETE FROM meal_plan_slots WHERE id = ?", target);
			})));
			if (!locked.await(5, TimeUnit.SECONDS)) {
				throw new IllegalStateException("다른 트랜잭션이 칸을 잠그지 못함");
			}
			return steps(invocation.getArgument(0), soySauce());
		});

		replace(me, target).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SLOT_NOT_FOUND"));

		deleting.getFirst().get(10, TimeUnit.SECONDS);
		assertThat(recipeUsage()).isZero();
		assertThat(count("SELECT COUNT(*) FROM recipes WHERE user_id = ? AND title = ?", me, NEW_TITLE)).isZero();
		assertThat(events("meal_slot_replace_failed")).singleElement().satisfies(event -> assertThat(event)
				.containsEntry("error_code", "SLOT_NOT_FOUND").containsEntry("has_duration", true));
	}

	private static void pause(Duration duration) {
		try {
			Thread.sleep(duration.toMillis());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}

	// ---- 장바구니(#91) ----

	@Test
	void 교체하면_새_레시피의_살_재료와_냉장고에_없는_AI_양념을_그_칸_출처로_장바구니에_담는다() throws Exception {
		Long target = target();
		aiWritesSteps();

		replace(me, target).andExpect(status().isOk()).andExpect(jsonPath("$.cartAddedCount").value(5));

		Long newRecipe = (Long) slotRow(target).get("recipe_id");
		// 냉장고 재료(오징어)와 양 없는 재료(고추장 약간)는 담지 않는다. 살 재료는 사전 단위, 간장 1큰술은 15ml
		assertThat(cartRowsOf(newRecipe)).extracting(row -> row.get("name"), row -> row.get("unit"),
						row -> ((BigDecimal) row.get("amount")).stripTrailingZeros(), row -> row.get("meal_plan_slot_id"))
				.containsExactlyInAnyOrder(
						tuple("간장", "ML", BigDecimal.valueOf(15), target),
						tuple("당근", "EA", new BigDecimal("0.6"), target),
						tuple("쌀", "KG", new BigDecimal("0.16"), target),
						tuple("양배추", "EA", new BigDecimal("0.2"), target),
						tuple("양파", "EA", new BigDecimal("0.6"), target));
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForMap("""
				SELECT properties->>'cart_source' AS source, properties->>'item_count' AS item_count
				FROM events WHERE event_name = 'cart_item_added' AND user_id = ?
				""", me)).containsEntry("source", "meal_plan").containsEntry("item_count", "5");
	}

	@Test
	void 새_레시피의_재료와_양념이_모두_냉장고에_있으면_담은_개수는_0이다() throws Exception {
		// 대두를 빼면 후보는 오징어볶음뿐(오징어덮밥·찌개류는 고추장·된장). 곁재료 양파·양배추·당근도 냉장고에 있고 AI 양념은 소금 꼬집
		Long target = slot(TODAY.plusDays(1), "DINNER", "김치찌개", 100);
		exclude(AllergenCode.SOYBEAN);
		fridge(me, "양파", "VEGETABLE", 5, "EA", TODAY.plusDays(30));
		fridge(me, "양배추", "VEGETABLE", 1, "EA", TODAY.plusDays(30));
		fridge(me, "당근", "VEGETABLE", 3, "EA", TODAY.plusDays(30));
		given(mealPlanAiAdapter.writeSlot(any())).willAnswer(invocation -> steps(invocation.getArgument(0),
				new SlotIngredient(null, "소금", null, RecipeUnit.PINCH)));

		replace(me, target).andExpect(status().isOk())
				.andExpect(jsonPath("$.title").value(OLD_TITLE))
				.andExpect(jsonPath("$.cartAddedCount").value(0));

		assertThat(count("SELECT COUNT(*) FROM cart_items WHERE user_id = ?", me)).isZero();
	}

	@Test
	void 교체하면_바꾸기_전_레시피로_담고_손대지_않은_행은_지우고_고친_행은_연결만_비운다() throws Exception {
		Long target = target();
		Long oldRecipe = (Long) slotRow(target).get("recipe_id");
		Long other = slot(TODAY.plusDays(2), "DINNER", "오징어무침", 100);
		Long untouched = cartItem(me, oldRecipe, target, "굴소스", 3, "TBSP");
		Long edited = cartItem(me, oldRecipe, target, "고춧가루", 3, "TBSP", true);
		Long otherRow = cartItem(me, (Long) slotRow(other).get("recipe_id"), other, "굴소스", 2, "TBSP");
		aiWritesSteps();

		replace(me, target).andExpect(status().isOk());

		assertThat(cartRow(untouched)).isNull();
		// 고친 행은 원본 레시피·수량을 그대로 두고 칸 연결만 비운다. 수정 시각도 바꾸지 않는다
		assertThat(cartRow(edited)).containsEntry("recipe_id", oldRecipe).containsEntry("meal_plan_slot_id", null)
				.containsEntry("untouched", false);
		assertThat(((BigDecimal) cartRow(edited).get("amount")).stripTrailingZeros()).isEqualTo(BigDecimal.valueOf(3));
		// 다른 칸에서 담은 행은 건드리지 않는다
		assertThat(cartRow(otherRow)).containsEntry("meal_plan_slot_id", other);
	}

	@Test
	void 장바구니에서_수량을_바꾸거나_영수증으로_일부_차감한_행은_교체해도_남고_연결만_비운다() throws Exception {
		Long target = target();
		Long oldRecipe = (Long) slotRow(target).get("recipe_id");
		Long changed = cartItem(me, oldRecipe, target, "돼지고기", 300, "G");
		Long deducted = cartItem(me, oldRecipe, target, "애호박", 500, "G");
		Long untouched = cartItem(me, oldRecipe, target, "굴소스", 3, "TBSP");
		// 실제로는 담은 뒤 시간이 지나 고친다. 시험 시계는 멈춰 있으므로 앞으로 돌린다
		clock.advance(Duration.ofMinutes(1));
		updateCart.updateAmount(me, changed, BigDecimal.valueOf(400));
		deductCart.deduct(me, List.of(new CartDeductionCommand(deducted, "애호박", BigDecimal.valueOf(200),
				IngredientUnit.G)));
		aiWritesSteps();

		replace(me, target).andExpect(status().isOk());

		assertThat(cartRow(untouched)).isNull();
		assertThat(cartRow(changed)).containsEntry("recipe_id", oldRecipe).containsEntry("meal_plan_slot_id", null);
		assertThat((BigDecimal) cartRow(changed).get("amount")).isEqualByComparingTo("400");
		assertThat(cartRow(deducted)).containsEntry("recipe_id", oldRecipe).containsEntry("meal_plan_slot_id", null);
		assertThat((BigDecimal) cartRow(deducted).get("amount")).isEqualByComparingTo("300");
	}

	@Test
	void 바꾸기_전_레시피를_저장해_뒀으면_그_행은_남기고_연결만_비운다() throws Exception {
		Long target = target();
		Long oldRecipe = (Long) slotRow(target).get("recipe_id");
		Long untouched = cartItem(me, oldRecipe, target, "굴소스", 3, "TBSP");
		jdbcTemplate.update("INSERT INTO saved_recipes (user_id, recipe_id, is_favorite, saved_at) VALUES (?, ?, false, ?)",
				me, oldRecipe, LocalDateTime.now(clock));
		aiWritesSteps();

		replace(me, target).andExpect(status().isOk());

		assertThat(cartRow(untouched)).containsEntry("recipe_id", oldRecipe).containsEntry("meal_plan_slot_id", null);
	}

	@Test
	void 교체_저장이_실패하면_장바구니도_그대로다() throws Exception {
		Long target = slot(TODAY, "DINNER", OLD_TITLE, 100);
		Long oldRecipe = (Long) slotRow(target).get("recipe_id");
		Long oldRow = cartItem(me, oldRecipe, target, "굴소스", 3, "TBSP");
		// AI를 기다리는 동안 다른 요청이 하루 횟수를 다 써서 마지막 차감에서 실패한다
		given(mealPlanAiAdapter.writeSlot(any())).willAnswer(invocation -> {
			useRecipeQuota(2);
			return steps(invocation.getArgument(0), soySauce());
		});

		replace(me, target).andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("GENERATION_LIMIT_EXCEEDED"));

		assertThat(slotRow(target).get("recipe_id")).isEqualTo(oldRecipe);
		assertThat(cartRow(oldRow)).containsEntry("meal_plan_slot_id", target);
		assertThat(count("SELECT COUNT(*) FROM cart_items WHERE user_id = ?", me)).isEqualTo(1);
	}
}
