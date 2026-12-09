package com.remake.mealplan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.mealplan.application.port.in.MarkMealSlotCookedUseCase;
import com.remake.mealplan.application.port.out.MealPlanAiBusyException;
import com.remake.mealplan.application.port.out.MealStepsAiPort.MealSteps;
import com.remake.mealplan.application.port.out.MealStepsAiPort.MealStepsRequest;
import com.remake.mealplan.domain.SlotIngredient;
import com.remake.recipe.domain.RecipeUnit;
import com.remake.support.IntegrationTestSupport;
import com.remake.user.domain.AllergenCode;

/**
 * API 38 식단표 생성: 접수(202·거절)와 서버 작업(완성·실패). 기본 시각 2026-03-04 10:00(서울), 일반 회원은 월 1회·최대 5일.
 *
 * <p>서버 작업은 실제 요리 목록(dishes.json)으로 고르고 조리법 AI만 가짜다(#707). 냉장고를 돼지고기 하나로 두면 고단백·저녁 후보는
 * 돼지고기가 필수인 요리 4개(2인분 300g)와 곁재료인 고추장찌개(2인분 100g)뿐이다. 그래서 돼지고기 250g이면 고추장찌개만 이틀 나온다.
 * 어떤 요리를 고르는지는 씨앗(식단표 id)에 따라 바뀌므로, 요리에 따라 달라지는 값(살 재료 수 등)은 저장된 값끼리 맞는지로 본다.
 */
class MealPlanGenerateApiTest extends IntegrationTestSupport {

	private static final String URL = "/api/v1/user/meal-plans/generate";
	private static final LocalDate TODAY = LocalDate.of(2026, 3, 4);

	@Autowired
	private MarkMealSlotCookedUseCase markMealSlotCookedUseCase;

	// ---- 요청·준비 ----

	private ResultActions generate(Long userId, String body) throws Exception {
		return mockMvc.perform(post(URL)
				.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId)
				.contentType(MediaType.APPLICATION_JSON)
				.content(body));
	}

	private static String body(LocalDate startDate, String mealTypes, boolean overwrite) {
		return """
				{"startDate":"%s","purpose":"HIGH_PROTEIN","mealTypes":%s,"servings":2,"overwrite":%s}
				""".formatted(startDate, mealTypes, overwrite);
	}

	/** 냉장고 돼지고기(g, 기한 넉넉함). */
	private Long pork(Long userId, int grams) {
		return pork(userId, grams, TODAY.plusDays(30));
	}

	private Long pork(Long userId, int grams, LocalDate expirationDate) {
		return fridgeItem(userId, "돼지고기", "MEAT", grams, "G", expirationDate);
	}

	/** 냉장고 재료(카테고리·단위를 고름, 기한 넉넉함). */
	private Long fridgeItem(Long userId, String name, String categoryCode, int amount, String unit) {
		return fridgeItem(userId, name, categoryCode, amount, unit, TODAY.plusDays(30));
	}

	private Long fridgeItem(Long userId, String name, String categoryCode, int amount, String unit,
			LocalDate expirationDate) {
		LocalDateTime now = LocalDateTime.now(clock);
		return jdbcTemplate.queryForObject("""
				INSERT INTO ingredients (user_id, category_id, name, storage, expiration_date, amount, initial_amount,
				                         unit, price, created_at, updated_at)
				VALUES (?, ?, ?, 'FRIDGE', ?, ?, ?, ?, NULL, ?, ?)
				RETURNING id
				""", Long.class, userId, categoryId(categoryCode), name, expirationDate, amount, amount, unit, now, now);
	}

	/** 이미 완성된 식단표 하나(칸은 따로 넣는다). */
	private Long completedPlan(Long userId, LocalDate startDate, int days) {
		LocalDateTime now = LocalDateTime.now(clock);
		return jdbcTemplate.queryForObject("""
				INSERT INTO meal_plans (user_id, start_date, purpose, meal_types, servings, generated_days, status,
				                        created_at, updated_at)
				VALUES (?, ?, 'BALANCED', 'DINNER', 1, ?, 'COMPLETED', ?, ?)
				RETURNING id
				""", Long.class, userId, startDate, days, now, now);
	}

	/** 저녁 칸 하나. 레시피는 냉장고 재료 하나를 grams만큼 쓴다. */
	private Long slot(Long userId, Long mealPlanId, LocalDate date, Long fridgeId, int grams, boolean cooked) {
		Long recipeId = createRecipe(userId);
		jdbcTemplate.update("""
				INSERT INTO recipe_ingredients (recipe_id, ingredient_id, name, amount, unit, sort_order, created_at)
				VALUES (?, ?, '돼지고기', ?, 'G', 0, ?)
				""", recipeId, fridgeId, grams, LocalDateTime.now(clock));
		LocalDateTime now = LocalDateTime.now(clock);
		return jdbcTemplate.queryForObject("""
				INSERT INTO meal_plan_slots (meal_plan_id, slot_date, meal_type, recipe_id, cooked_at, created_at,
				                             updated_at)
				VALUES (?, ?, 'DINNER', ?, ?, ?, ?)
				RETURNING id
				""", Long.class, mealPlanId, date, recipeId, cooked ? now : null, now, now);
	}

	/** 조리법 AI 가짜: 요청한 칸마다 단계 2개·팁과 간장 1큰술. */
	private void aiWritesSteps() {
		given(mealPlanAiAdapter.writePlan(any())).willAnswer(stepsFor(BigDecimal.ONE));
	}

	private static Answer<List<MealSteps>> stepsFor(BigDecimal soySauceTbsp) {
		return invocation -> {
			MealStepsRequest request = invocation.getArgument(0);
			return request.slots().stream()
					.map(slot -> new MealSteps(slot.date(), slot.mealType(), "밥과 곁들인다.",
							List.of("재료를 손질한다.", "간장으로 간해 익힌다."),
							List.of(new SlotIngredient(null, "간장", soySauceTbsp, RecipeUnit.TBSP))))
					.toList();
		};
	}

	/** 장바구니 행 하나(식단표에서 담은 것). edited면 담은 뒤 수량을 고친 행(updated_at이 created_at보다 뒤). */
	private Long cartItem(Long userId, Long recipeId, Long slotId, String name, int amount, boolean edited) {
		LocalDateTime now = LocalDateTime.now(clock);
		return jdbcTemplate.queryForObject("""
				INSERT INTO cart_items (user_id, recipe_id, meal_plan_slot_id, category_id, name, amount, unit,
				                        created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, ?, 'TBSP', ?, ?)
				RETURNING id
				""", Long.class, userId, recipeId, slotId, categoryId("SEASONING"), name, amount, now,
				edited ? now.plusMinutes(5) : now);
	}

	private void exclude(Long userId, AllergenCode... codes) {
		for (AllergenCode code : codes) {
			jdbcTemplate.update("INSERT INTO user_excluded_ingredients (user_id, allergen_code) VALUES (?, ?)", userId,
					code.name());
		}
	}

	private Map<String, Object> mealPlan(Long id) {
		return jdbcTemplate.queryForMap("SELECT status, generated_days FROM meal_plans WHERE id = ?", id);
	}

	private Long newestPlanId(Long userId) {
		return jdbcTemplate.queryForObject("SELECT MAX(id) FROM meal_plans WHERE user_id = ?", Long.class, userId);
	}

	private List<LocalDate> slotDates(Long mealPlanId) {
		return jdbcTemplate.queryForList("SELECT slot_date FROM meal_plan_slots WHERE meal_plan_id = ? ORDER BY slot_date",
				LocalDate.class, mealPlanId);
	}

	/** 식단표 칸 레시피의 재료 중 장바구니로 갈 줄(냉장고와 이어지지 않고 양이 있고 물이 아님) 수. */
	private int shortageLines(Long mealPlanId) {
		return count("""
				SELECT COUNT(*) FROM meal_plan_slots s JOIN recipe_ingredients i ON i.recipe_id = s.recipe_id
				WHERE s.meal_plan_id = ? AND i.ingredient_id IS NULL AND i.amount IS NOT NULL
				  AND i.unit NOT IN ('PINCH', 'TO_TASTE') AND i.name <> '물'
				""", mealPlanId);
	}

	private List<Long> savedFridgeIds(Long planId) {
		return jdbcTemplate.queryForList("""
				SELECT i.ingredient_id FROM meal_plan_slots s JOIN recipe_ingredients i ON i.recipe_id = s.recipe_id
				WHERE s.meal_plan_id = ? AND i.ingredient_id IS NOT NULL AND i.name = '돼지고기' ORDER BY s.slot_date
				""", Long.class, planId);
	}

	private int count(String sql, Object... args) {
		return jdbcTemplate.queryForObject(sql, Integer.class, args);
	}

	private String completedMessage(Long planId) {
		return jdbcTemplate.queryForObject(
				"SELECT message FROM notifications WHERE type = 'MEAL_PLAN_COMPLETED' AND meal_plan_id = ?",
				String.class, planId);
	}

	private String eventProperty(String eventName, String property) {
		awaitEventWrites();
		return jdbcTemplate.queryForObject("SELECT properties->>? FROM events WHERE event_name = ?", String.class,
				property, eventName);
	}

	// ---- 접수 ----


	@Test
	void 접수하면_202와_GENERATING을_바로_돌려준다() throws Exception {
		Long userId = createUser();
		pork(userId, 5000);
		aiWritesSteps();

		generate(userId, body(TODAY, "[\"DINNER\"]", false))
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.mealPlanId").isNumber())
				.andExpect(jsonPath("$.status").value("GENERATING"));
	}

	@Test
	void 접수하면_고른_식단_목적을_다음_기본값으로_기억하고_거절된_요청은_바꾸지_않는다() throws Exception {
		// 냉장고가 비어 생성은 재료 부족으로 실패하지만(차감 없음) 고른 목적은 기억한다
		Long userId = createUser();

		generate(userId, body(TODAY, "[\"DINNER\"]", false)).andExpect(status().isAccepted());
		awaitMealPlanJobs();
		assertThat(lastMealPurpose(userId)).isEqualTo("HIGH_PROTEIN");

		generate(userId, purposeBody(TODAY.minusDays(1), "DIET")).andExpect(status().isBadRequest());
		assertThat(lastMealPurpose(userId)).isEqualTo("HIGH_PROTEIN");

		generate(userId, purposeBody(TODAY, "DIET")).andExpect(status().isAccepted());
		awaitMealPlanJobs();
		mockMvc.perform(get("/api/v1/user/profile").requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.lastMealPurpose").value("DIET"));
	}

	private String lastMealPurpose(Long userId) {
		return jdbcTemplate.queryForObject("SELECT last_meal_purpose FROM users WHERE id = ?", String.class, userId);
	}

	private static String purposeBody(LocalDate startDate, String purpose) {
		return """
				{"startDate":"%s","purpose":"%s","mealTypes":["DINNER"],"servings":2}
				""".formatted(startDate, purpose);
	}

	@Test
	void 지난_시작일은_PAST_DATE_NOT_ALLOWED다() throws Exception {
		Long userId = createUser();

		generate(userId, body(TODAY.minusDays(1), "[\"DINNER\"]", false))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("PAST_DATE_NOT_ALLOWED"));
		assertThat(count("SELECT COUNT(*) FROM meal_plans")).isZero();
	}

	@Test
	void 끼니가_없거나_중복이면_INVALID_INPUT이다() throws Exception {
		Long userId = createUser();

		generate(userId, body(TODAY, "[]", false))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		generate(userId, body(TODAY, "[\"DINNER\",\"DINNER\"]", false))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
	}

	@Test
	void 식사_인원이_1부터_50_밖이면_INVALID_INPUT이다() throws Exception {
		Long userId = createUser();

		for (int servings : new int[] {0, 51}) {
			generate(userId, """
					{"startDate":"%s","purpose":"BALANCED","mealTypes":["DINNER"],"servings":%d}
					""".formatted(TODAY, servings))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
					.andExpect(jsonPath("$.fieldErrors[0].field").value("servings"));
		}
		assertThat(count("SELECT COUNT(*) FROM meal_plans WHERE user_id = ?", userId)).isZero();
	}

	@Test
	void 생성_중인_식단표가_있으면_MEAL_PLAN_IN_PROGRESS다() throws Exception {
		Long userId = createUser();
		LocalDateTime now = LocalDateTime.now(clock);
		jdbcTemplate.update("""
				INSERT INTO meal_plans (user_id, start_date, meal_types, servings, status, created_at, updated_at)
				VALUES (?, ?, 'DINNER', 1, 'GENERATING', ?, ?)
				""", userId, TODAY, now, now);

		generate(userId, body(TODAY.plusDays(10), "[\"DINNER\"]", false))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("MEAL_PLAN_IN_PROGRESS"));
		assertThat(count("SELECT COUNT(*) FROM meal_plans WHERE user_id = ?", userId)).isEqualTo(1);
	}

	@Test
	void 이번_달_횟수를_다_쓰면_429이고_quota_exceeded를_남긴다() throws Exception {
		Long userId = createUser();
		jdbcTemplate.update("INSERT INTO usage_logs (user_id, type, created_at) VALUES (?, 'MEAL_PLAN', ?)", userId,
				TODAY.withDayOfMonth(1).atStartOfDay());

		generate(userId, body(TODAY, "[\"DINNER\"]", false))
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("MEAL_PLAN_LIMIT_EXCEEDED"));

		assertThat(count("SELECT COUNT(*) FROM meal_plans WHERE user_id = ?", userId)).isZero();
		assertThat(eventProperty("quota_exceeded", "limit_feature")).isEqualTo("meal_plan");
		assertThat(eventProperty("quota_exceeded", "used_count")).isEqualTo("1");
	}

	@Test
	void 지난달_기록은_이번_달_횟수에_세지_않는다() throws Exception {
		Long userId = createUser();
		jdbcTemplate.update("INSERT INTO usage_logs (user_id, type, created_at) VALUES (?, 'MEAL_PLAN', ?)", userId,
				TODAY.withDayOfMonth(1).atStartOfDay().minusSeconds(1));
		pork(userId, 5000);
		aiWritesSteps();

		generate(userId, body(TODAY, "[\"DINNER\"]", false)).andExpect(status().isAccepted());
	}

	@Test
	void 기존_식단과_겹치면_덮어쓰기_없이는_MEAL_PLAN_OVERLAP과_겹치는_날짜를_돌려준다() throws Exception {
		Long userId = createUser();
		Long fridgeId = pork(userId, 5000);
		Long oldPlan = completedPlan(userId, TODAY.plusDays(1), 1);
		slot(userId, oldPlan, TODAY.plusDays(1), fridgeId, 100, false);

		generate(userId, body(TODAY, "[\"BREAKFAST\"]", false))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("MEAL_PLAN_OVERLAP"))
				.andExpect(jsonPath("$.details.overlappingDates[0]").value("2026-03-05"));
		assertThat(count("SELECT COUNT(*) FROM meal_plans WHERE user_id = ?", userId)).isEqualTo(1);
	}

	// ---- 서버 작업: 완성 ----

	@Test
	void 작업이_성공하면_칸_레시피_월_차감_완성_알림_이벤트가_남는다() throws Exception {
		Long userId = createUser();
		Long porkId = pork(userId, 5000);
		aiWritesSteps();

		generate(userId, body(TODAY, "[\"DINNER\"]", false)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		Long planId = newestPlanId(userId);
		assertThat(mealPlan(planId)).containsEntry("status", "COMPLETED").containsEntry("generated_days", 5);
		assertThat(slotDates(planId)).containsExactly(TODAY, TODAY.plusDays(1), TODAY.plusDays(2), TODAY.plusDays(3),
				TODAY.plusDays(4));
		assertThat(count("SELECT COUNT(*) FROM recipes WHERE user_id = ? AND source = 'MEAL_PLAN' AND servings = 2",
				userId)).isEqualTo(5);
		// 칸마다 냉장고 돼지고기를 쓰고(#78), 조리법은 AI가 쓴 단계다
		assertThat(savedFridgeIds(planId)).hasSize(5).containsOnly(porkId);
		assertThat(count("""
				SELECT COUNT(*) FROM meal_plan_slots s JOIN recipe_steps t ON t.recipe_id = s.recipe_id
				WHERE s.meal_plan_id = ?
				""", planId)).isEqualTo(10);
		assertThat(count("SELECT COUNT(*) FROM usage_logs WHERE user_id = ? AND type = 'MEAL_PLAN'", userId))
				.isEqualTo(1);
		assertThat(count("""
				SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = 'MEAL_PLAN_COMPLETED' AND meal_plan_id = ?
				""", userId, planId)).isEqualTo(1);
		int cartRows = count("SELECT COUNT(*) FROM cart_items WHERE user_id = ?", userId);
		assertThat(completedMessage(planId)).endsWith(
				"부터 5일 치 식단표가 완성됐어요. 부족한 재료 " + cartRows + "개를 장바구니에 담았어요");
		assertThat(eventProperty("meal_plan_generated", "generated_days")).isEqualTo("5");
		// shortage_count는 저장한 칸의 장바구니로 갈 줄 수(K6). 냉장고에 없는 간장(AI 양념)은 칸마다 한 줄
		assertThat(eventProperty("meal_plan_generated", "shortage_count"))
				.isEqualTo(String.valueOf(shortageLines(planId)));
		assertThat(shortageLines(planId)).isGreaterThanOrEqualTo(5);
		assertThat(eventProperty("meal_plan_generated", "cart_added_count")).isEqualTo(String.valueOf(cartRows));
		assertThat(eventProperty("meal_plan_generated", "remaining_quota")).isEqualTo("0");
		assertThat(count("""
				SELECT COUNT(*) FROM cart_items c JOIN meal_plan_slots s ON s.id = c.meal_plan_slot_id
				WHERE c.user_id = ? AND s.meal_plan_id = ? AND c.recipe_id = s.recipe_id AND c.name = '간장'
				""", userId, planId)).isEqualTo(5);
		assertThat(eventProperty("meal_plan_generated", "was_overwritten")).isEqualTo("false");
	}

	@Test
	void 조리법_AI에는_고른_요리와_재료_쓰지_말_재료_냉장고_기본_양념을_보낸다() throws Exception {
		Long userId = createUser();
		pork(userId, 5000);
		fridgeItem(userId, "참기름", "SEASONING", 300, "ML");
		exclude(userId, AllergenCode.MILK, AllergenCode.EGG);
		aiWritesSteps();

		generate(userId, body(TODAY, "[\"DINNER\"]", false)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		ArgumentCaptor<MealStepsRequest> request = ArgumentCaptor.forClass(MealStepsRequest.class);
		verify(mealPlanAiAdapter, times(1)).writePlan(request.capture());
		assertThat(request.getValue().slots()).hasSize(5).allSatisfy(slot -> {
			assertThat(slot.minutes()).isPositive();
			assertThat(slot.ingredients()).extracting(SlotIngredient::name).contains("돼지고기");
		});
		assertThat(request.getValue().servings()).isEqualTo(2);
		assertThat(request.getValue().startDate()).isEqualTo(TODAY);
		assertThat(request.getValue().avoid()).contains("우유", "계란");
		assertThat(request.getValue().pantry()).containsExactly("참기름");
		// 계란 알레르기라 계란이 든 요리·곁재료는 고르지 않는다
		assertThat(count("""
				SELECT COUNT(*) FROM recipe_ingredients i JOIN recipes r ON r.id = i.recipe_id
				WHERE r.user_id = ? AND i.name IN ('계란', '달걀')
				""", userId)).isZero();
	}

	@Test
	void 고를_요리가_없는_날에서_멈추고_완성_알림에_부족_문장을_붙인다() throws Exception {
		// 고단백 2인분: 돼지고기가 필수인 요리는 하루 300g. 700g이면 이틀 뒤 100g이 남아 셋째 날은 고를 요리가 없다
		// (곁재료에만 단백질이 있는 고추장찌개는 고단백 후보가 아니다, #707 B1)
		Long userId = createUser();
		pork(userId, 700);
		aiWritesSteps();

		generate(userId, body(TODAY, "[\"DINNER\"]", false)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		Long planId = newestPlanId(userId);
		assertThat(mealPlan(planId)).containsEntry("status", "COMPLETED").containsEntry("generated_days", 2);
		assertThat(slotDates(planId)).containsExactly(TODAY, TODAY.plusDays(1));
		assertThat(completedMessage(planId)).contains("부터 2일 치 식단표가 완성됐어요. 재료가 부족해 2일 치만 만들었어요");
	}

	@Test
	void 다른_식단표에_배정된_양은_빼고_고른다() throws Exception {
		Long userId = createUser();
		Long porkId = pork(userId, 1400);
		Long otherPlan = completedPlan(userId, TODAY.plusDays(10), 1);
		slot(userId, otherPlan, TODAY.plusDays(10), porkId, 1100, false);
		aiWritesSteps();

		generate(userId, body(TODAY, "[\"DINNER\"]", false)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		// 남은 300g으로 돼지고기가 필수인 요리 하루(고단백 2인분 300g)
		assertThat(mealPlan(newestPlanId(userId))).containsEntry("status", "COMPLETED").containsEntry("generated_days", 1);
	}

	@Test
	void 같은_이름_냉장고_재료가_두_줄이면_기한이_빠른_줄부터_쓰고_모자라면_다른_줄을_쓴다() throws Exception {
		Long userId = createUser();
		Long early = pork(userId, 300, TODAY.plusDays(5));
		Long late = pork(userId, 5000);
		aiWritesSteps();

		generate(userId, body(TODAY, "[\"DINNER\"]", false)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		Long planId = newestPlanId(userId);
		assertThat(mealPlan(planId)).containsEntry("generated_days", 5);
		List<Long> used = savedFridgeIds(planId);
		assertThat(used.getFirst()).isEqualTo(early);
		assertThat(used).containsOnly(early, late).contains(late);
	}

	// ---- 서버 작업: 재료 부족(AI를 부르지 않음) ----

	@Test
	void 냉장고_재료가_없으면_AI를_부르지_않고_재료_부족으로_실패한다() throws Exception {
		Long userId = createUser();

		generate(userId, body(TODAY, "[\"DINNER\"]", false)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		Long planId = newestPlanId(userId);
		assertThat(mealPlan(planId)).containsEntry("status", "FAILED");
		verify(mealPlanAiAdapter, never()).writePlan(any());
		assertThat(count("SELECT COUNT(*) FROM usage_logs WHERE user_id = ?", userId)).isZero();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT message FROM notifications WHERE user_id = ? AND type = 'MEAL_PLAN_FAILED'", String.class,
				userId)).contains("냉장고 재료가 부족해");
		assertThat(eventProperty("meal_plan_generate_failed", "error_code")).isEqualTo("MEAL_PLAN_NO_INGREDIENTS");
	}

	@Test
	void 첫날부터_고를_요리가_없으면_AI를_부르지_않고_재료_부족으로_실패한다() throws Exception {
		// 50g: 곁재료로 쓰는 고추장찌개도 2인분 100g이라 못 고른다. 콜라는 어느 요리에도 없다
		Long userId = createUser();
		pork(userId, 50);
		fridgeItem(userId, "콜라", "BEVERAGE", 1500, "ML");

		generate(userId, body(TODAY, "[\"DINNER\"]", false)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		assertThat(mealPlan(newestPlanId(userId))).containsEntry("status", "FAILED");
		verify(mealPlanAiAdapter, never()).writePlan(any());
		assertThat(count("SELECT COUNT(*) FROM usage_logs WHERE user_id = ?", userId)).isZero();
		assertThat(eventProperty("meal_plan_generate_failed", "error_code")).isEqualTo("MEAL_PLAN_NO_INGREDIENTS");
	}

	@Test
	void 제외_재료에_해당하는_냉장고_재료만_있으면_AI를_부르지_않고_재료_부족으로_실패한다() throws Exception {
		Long userId = createUser();
		pork(userId, 5000);
		exclude(userId, AllergenCode.PORK);

		generate(userId, body(TODAY, "[\"DINNER\"]", false)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		verify(mealPlanAiAdapter, never()).writePlan(any());
		assertThat(eventProperty("meal_plan_generate_failed", "error_code")).isEqualTo("MEAL_PLAN_NO_INGREDIENTS");
	}

	@Test
	void 시작일_전에_소비기한이_끝나는_재료는_쓰지_않는다() throws Exception {
		Long userId = createUser();
		pork(userId, 5000, TODAY.plusDays(1));

		generate(userId, body(TODAY.plusDays(2), "[\"DINNER\"]", false)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		verify(mealPlanAiAdapter, never()).writePlan(any());
		assertThat(eventProperty("meal_plan_generate_failed", "error_code")).isEqualTo("MEAL_PLAN_NO_INGREDIENTS");
	}

	// ---- 서버 작업: 조리법 AI 응답(Q3) ----

	@Test
	void 조리법_응답에_빠진_칸이_있으면_그_칸만_다시_물어_만든다() throws Exception {
		Long userId = createUser();
		pork(userId, 5000);
		Answer<List<MealSteps>> all = stepsFor(BigDecimal.ONE);
		given(mealPlanAiAdapter.writePlan(any()))
				.willAnswer(invocation -> all.answer(invocation).subList(0, 1))
				.willAnswer(all);

		generate(userId, body(TODAY, "[\"DINNER\"]", false)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		ArgumentCaptor<MealStepsRequest> requests = ArgumentCaptor.forClass(MealStepsRequest.class);
		verify(mealPlanAiAdapter, times(2)).writePlan(requests.capture());
		assertThat(requests.getAllValues().get(1).slots()).hasSize(4);
		assertThat(mealPlan(newestPlanId(userId))).containsEntry("status", "COMPLETED").containsEntry("generated_days", 5);
	}

	@Test
	void 다시_물어도_칸이_빠지면_AI_INVALID_RESPONSE로_실패하고_횟수는_그대로다() throws Exception {
		Long userId = createUser();
		pork(userId, 5000);
		// 첫 칸은 단계가 비어 있다(쓸 수 없는 칸 = 빠진 칸)
		Answer<List<MealSteps>> all = stepsFor(BigDecimal.ONE);
		given(mealPlanAiAdapter.writePlan(any())).willAnswer(invocation -> all.answer(invocation).stream()
				.map(steps -> steps.date().equals(TODAY)
						? new MealSteps(steps.date(), steps.mealType(), steps.tips(), List.of(), steps.seasonings())
						: steps)
				.toList());

		generate(userId, body(TODAY, "[\"DINNER\"]", false)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		verify(mealPlanAiAdapter, times(2)).writePlan(any());
		assertThat(mealPlan(newestPlanId(userId))).containsEntry("status", "FAILED");
		assertThat(count("SELECT COUNT(*) FROM recipes WHERE user_id = ?", userId)).isZero();
		assertThat(count("SELECT COUNT(*) FROM usage_logs WHERE user_id = ?", userId)).isZero();
		assertThat(eventProperty("meal_plan_generate_failed", "error_code")).isEqualTo("AI_INVALID_RESPONSE");
	}

	@Test
	void 조리법_AI가_과부하로_거절하면_더_불러_만든다() throws Exception {
		Long userId = createUser();
		pork(userId, 5000);
		given(mealPlanAiAdapter.writePlan(any())).willThrow(new MealPlanAiBusyException(), new MealPlanAiBusyException(),
				new MealPlanAiBusyException()).willAnswer(stepsFor(BigDecimal.ONE));

		generate(userId, body(TODAY, "[\"DINNER\"]", false)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		verify(mealPlanAiAdapter, times(4)).writePlan(any());
		assertThat(mealPlan(newestPlanId(userId))).containsEntry("status", "COMPLETED");
	}

	@Test
	void 조리법_AI가_10번_모두_과부하면_AI_UPSTREAM_ERROR로_실패한다() throws Exception {
		Long userId = createUser();
		pork(userId, 5000);
		given(mealPlanAiAdapter.writePlan(any())).willThrow(new MealPlanAiBusyException());

		generate(userId, body(TODAY, "[\"DINNER\"]", false)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		verify(mealPlanAiAdapter, times(10)).writePlan(any());
		assertThat(mealPlan(newestPlanId(userId))).containsEntry("status", "FAILED");
		assertThat(eventProperty("meal_plan_generate_failed", "error_code")).isEqualTo("AI_UPSTREAM_ERROR");
	}

	// ---- 작업 제한 120초(#347). 시험용 시계는 멈춰 있어 AI 가짜 안에서 시계를 옮겨 시간이 흐른 것처럼 한다 ----

	@Test
	void 과부하로_다시_부르다_접수_뒤_120초에_닿으면_더_부르지_않고_AI_TIMEOUT으로_실패한다() throws Exception {
		Long userId = createUser();
		Long porkId = pork(userId, 5000);
		Long oldPlan = completedPlan(userId, TODAY.plusDays(1), 1);
		Long oldSlot = slot(userId, oldPlan, TODAY.plusDays(1), porkId, 100, false);
		given(mealPlanAiAdapter.writePlan(any())).willAnswer(invocation -> {
			clock.advance(Duration.ofSeconds(121));
			throw new MealPlanAiBusyException();
		});

		generate(userId, body(TODAY, "[\"DINNER\"]", true)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		verify(mealPlanAiAdapter, times(1)).writePlan(any());
		assertThat(mealPlan(newestPlanId(userId))).containsEntry("status", "FAILED");
		assertThat(eventProperty("meal_plan_generate_failed", "error_code")).isEqualTo("AI_TIMEOUT");
		assertThat(count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = 'MEAL_PLAN_FAILED'",
				userId)).isEqualTo(1);
		assertThat(count("SELECT COUNT(*) FROM usage_logs WHERE user_id = ?", userId)).isZero();
		assertThat(count("SELECT COUNT(*) FROM meal_plan_slots WHERE id = ?", oldSlot)).isEqualTo(1);
	}

	@Test
	void AI_답이_접수_뒤_120초가_지나서_오면_저장하지_않고_AI_TIMEOUT으로_실패한다() throws Exception {
		Long userId = createUser();
		Long porkId = pork(userId, 5000);
		Long oldPlan = completedPlan(userId, TODAY.plusDays(1), 1);
		Long oldSlot = slot(userId, oldPlan, TODAY.plusDays(1), porkId, 100, false);
		Answer<List<MealSteps>> valid = stepsFor(BigDecimal.ONE);
		given(mealPlanAiAdapter.writePlan(any())).willAnswer(invocation -> {
			clock.advance(Duration.ofSeconds(121));
			return valid.answer(invocation);
		});

		generate(userId, body(TODAY, "[\"DINNER\"]", true)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		Long newPlan = newestPlanId(userId);
		assertThat(mealPlan(newPlan)).containsEntry("status", "FAILED");
		assertThat(slotDates(newPlan)).isEmpty();
		assertThat(eventProperty("meal_plan_generate_failed", "error_code")).isEqualTo("AI_TIMEOUT");
		assertThat(count("SELECT COUNT(*) FROM usage_logs WHERE user_id = ?", userId)).isZero();
		assertThat(count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = 'MEAL_PLAN_COMPLETED'",
				userId)).isZero();
		assertThat(count("SELECT COUNT(*) FROM meal_plan_slots WHERE id = ?", oldSlot)).isEqualTo(1);
	}

	// ---- 덮어쓰기(#78) ----

	@Test
	void 덮어쓰면_요청_기간의_기존_칸을_바꾸고_오늘_요리한_칸과_범위_밖_칸은_남긴다() throws Exception {
		Long userId = createUser();
		Long porkId = pork(userId, 5000);
		Long oldPlan = completedPlan(userId, TODAY, 7);
		Long cookedToday = slot(userId, oldPlan, TODAY, porkId, 100, true);
		Long tomorrow = slot(userId, oldPlan, TODAY.plusDays(1), porkId, 100, false);
		Long outside = slot(userId, oldPlan, TODAY.plusDays(6), porkId, 100, false);
		aiWritesSteps();

		generate(userId, body(TODAY, "[\"DINNER\"]", true)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		Long newPlan = newestPlanId(userId);
		assertThat(mealPlan(newPlan)).containsEntry("status", "COMPLETED").containsEntry("generated_days", 5);
		// 오늘 저녁은 이미 요리해서 새로 채우지 않는다(반복 비교에는 넣는다, Q1)
		assertThat(slotDates(newPlan)).containsExactly(TODAY.plusDays(1), TODAY.plusDays(2), TODAY.plusDays(3),
				TODAY.plusDays(4));
		assertThat(count("SELECT COUNT(*) FROM meal_plan_slots WHERE id = ?", cookedToday)).isEqualTo(1);
		assertThat(count("SELECT COUNT(*) FROM meal_plan_slots WHERE id = ?", tomorrow)).isZero();
		assertThat(count("SELECT COUNT(*) FROM meal_plan_slots WHERE id = ?", outside)).isEqualTo(1);
		assertThat(eventProperty("meal_plan_generated", "was_overwritten")).isEqualTo("true");
	}

	@Test
	void 덮어쓰는_동안_오늘_칸을_요리하면_그_칸은_남기고_그_끼니는_새로_채우지_않는다() throws Exception {
		// 덮어쓸 칸은 AI를 부르기 전에 정한다. AI를 기다리는 사이 오늘 칸을 요리하면 완성 때 다시 확인해 남겨야 한다
		Long userId = createUser();
		Long porkId = pork(userId, 5000);
		Long oldPlan = completedPlan(userId, TODAY, 5);
		Long today = slot(userId, oldPlan, TODAY, porkId, 100, false);
		Long tomorrow = slot(userId, oldPlan, TODAY.plusDays(1), porkId, 100, false);
		Long todayRecipe = jdbcTemplate.queryForObject("SELECT recipe_id FROM meal_plan_slots WHERE id = ?",
				Long.class, today);
		Answer<List<MealSteps>> ai = stepsFor(BigDecimal.ONE);
		given(mealPlanAiAdapter.writePlan(any())).willAnswer(invocation -> {
			markMealSlotCookedUseCase.markCooked(userId, today, todayRecipe);
			return ai.answer(invocation);
		});

		generate(userId, body(TODAY, "[\"DINNER\"]", true)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		Long newPlan = newestPlanId(userId);
		assertThat(mealPlan(newPlan)).containsEntry("status", "COMPLETED").containsEntry("generated_days", 5);
		assertThat(slotDates(newPlan)).containsExactly(TODAY.plusDays(1), TODAY.plusDays(2), TODAY.plusDays(3),
				TODAY.plusDays(4));
		assertThat(count("SELECT COUNT(*) FROM meal_plan_slots WHERE id = ? AND cooked_at IS NOT NULL", today))
				.isEqualTo(1);
		assertThat(count("SELECT COUNT(*) FROM meal_plan_slots WHERE id = ?", tomorrow)).isZero();
		// 남긴 끼니의 레시피도 만들지 않는다
		assertThat(count("SELECT COUNT(*) FROM recipes WHERE user_id = ? AND source = 'MEAL_PLAN'", userId))
				.isEqualTo(4);
		assertThat(eventProperty("meal_plan_generated", "was_overwritten")).isEqualTo("true");
	}

	@Test
	void 덮어쓰면_기존_칸의_재료를_처음부터_쓰고_못_만든_뒤쪽_날은_빈_날이_된다() throws Exception {
		// 돼지고기 700g을 기존 식단 5일이 하루 140g씩 모두 잡아 둠. 같은 5일을 덮어쓰면 700g을 처음부터 돌려받아
		// 돼지고기가 필수인 요리(고단백 2인분 300g) 이틀을 만들고, 3~5일의 기존 칸은 지워 빈 날이 된다(#78 11-24)
		Long userId = createUser();
		Long porkId = pork(userId, 700);
		Long oldPlan = completedPlan(userId, TODAY, 5);
		for (int day = 0; day < 5; day++) {
			slot(userId, oldPlan, TODAY.plusDays(day), porkId, 140, false);
		}
		aiWritesSteps();

		generate(userId, body(TODAY, "[\"DINNER\"]", true)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		Long newPlan = newestPlanId(userId);
		assertThat(mealPlan(newPlan)).containsEntry("status", "COMPLETED").containsEntry("generated_days", 2);
		assertThat(slotDates(newPlan)).containsExactly(TODAY, TODAY.plusDays(1));
		assertThat(count("SELECT COUNT(*) FROM meal_plan_slots WHERE meal_plan_id = ?", oldPlan)).isZero();
		assertThat(eventProperty("meal_plan_generated", "was_overwritten")).isEqualTo("true");
	}

	@Test
	void 덮어쓰기가_실패하면_기존_식단과_횟수가_그대로다() throws Exception {
		Long userId = createUser();
		Long porkId = pork(userId, 5000);
		Long oldPlan = completedPlan(userId, TODAY.plusDays(1), 1);
		Long oldSlot = slot(userId, oldPlan, TODAY.plusDays(1), porkId, 100, false);
		given(mealPlanAiAdapter.writePlan(any())).willThrow(new BusinessException(ErrorCode.AI_TIMEOUT));

		generate(userId, body(TODAY, "[\"DINNER\"]", true)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		verify(mealPlanAiAdapter, times(2)).writePlan(any());
		assertThat(mealPlan(newestPlanId(userId))).containsEntry("status", "FAILED");
		assertThat(count("SELECT COUNT(*) FROM meal_plan_slots WHERE id = ?", oldSlot)).isEqualTo(1);
		assertThat(count("SELECT COUNT(*) FROM usage_logs WHERE user_id = ?", userId)).isZero();
		assertThat(count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = 'MEAL_PLAN_FAILED'",
				userId)).isEqualTo(1);
		assertThat(eventProperty("meal_plan_generate_failed", "error_code")).isEqualTo("AI_TIMEOUT");
	}

	@Test
	void 알림을_끈_회원도_완성_알림을_받는다() throws Exception {
		Long userId = createUser();
		jdbcTemplate.update("UPDATE users SET notification_enabled = false WHERE id = ?", userId);
		pork(userId, 5000);
		aiWritesSteps();

		generate(userId, body(TODAY, "[\"DINNER\"]", false)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		assertThat(count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = 'MEAL_PLAN_COMPLETED'",
				userId)).isEqualTo(1);
	}

	@Test
	void 완성된_뒤에는_다시_만들_수_있지만_이번_달_횟수는_남지_않는다() throws Exception {
		Long userId = createUser();
		pork(userId, 5000);
		aiWritesSteps();

		generate(userId, body(TODAY, "[\"DINNER\"]", false)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		generate(userId, body(TODAY.plusDays(20), "[\"DINNER\"]", false))
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("MEAL_PLAN_LIMIT_EXCEEDED"));
	}

	// ---- 부족 재료 장바구니(#91, #707 E1·E2·U1) ----

	@Test
	void 살_재료는_칸_출처로_담고_냉장고에_같은_이름이_있어도_단위를_못_바꾸면_담는다() throws Exception {
		Long userId = createUser();
		pork(userId, 5000);
		// 간장을 병(EA)으로 등록: AI의 큰술을 바꿀 수 없어 냉장고에 붙이지 않고 장바구니에 담는다(U1, E1 삭제)
		Long soyId = fridgeItem(userId, "간장", "SEASONING", 1, "EA");
		aiWritesSteps();

		generate(userId, body(TODAY, "[\"DINNER\"]", false)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		Long planId = newestPlanId(userId);
		assertThat(mealPlan(planId)).containsEntry("status", "COMPLETED");
		assertThat(jdbcTemplate.queryForList("""
				SELECT c.unit, g.code, c.recipe_id = s.recipe_id AS same_recipe
				FROM cart_items c JOIN meal_plan_slots s ON s.id = c.meal_plan_slot_id
				JOIN ingredient_categories g ON g.id = c.category_id
				WHERE c.user_id = ? AND c.name = '간장'
				""", userId)).hasSize(5).allSatisfy(row -> {
					assertThat(row).containsEntry("unit", "ML").containsEntry("code", "SEASONING")
							.containsEntry("same_recipe", true);
				});
		assertThat(count("SELECT COUNT(*) FROM recipe_ingredients WHERE ingredient_id = ?", soyId)).isZero();
		// 살 재료는 모두 카테고리가 있어 담긴다(사전·요리 목록 카테고리 표)
		assertThat(count("SELECT COUNT(*) FROM cart_items WHERE user_id = ?", userId))
				.isEqualTo(Integer.parseInt(eventProperty("meal_plan_generated", "cart_added_count")));
		assertThat(eventProperty("cart_item_added", "cart_source")).isEqualTo("meal_plan");
	}

	@Test
	void 덮어쓰면_지운_칸에서_담고_손대지_않은_장바구니_행은_지우고_고친_행은_연결만_비운다() throws Exception {
		Long userId = createUser();
		Long porkId = pork(userId, 5000);
		Long oldPlan = completedPlan(userId, TODAY.plusDays(1), 1);
		Long oldSlot = slot(userId, oldPlan, TODAY.plusDays(1), porkId, 100, false);
		Long oldRecipe = jdbcTemplate.queryForObject("SELECT recipe_id FROM meal_plan_slots WHERE id = ?", Long.class,
				oldSlot);
		Long untouched = cartItem(userId, oldRecipe, oldSlot, "굴소스", 3, false);
		Long edited = cartItem(userId, oldRecipe, oldSlot, "고춧가루", 3, true);
		aiWritesSteps();

		generate(userId, body(TODAY, "[\"DINNER\"]", true)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		assertThat(count("SELECT COUNT(*) FROM meal_plan_slots WHERE id = ?", oldSlot)).isZero();
		assertThat(count("SELECT COUNT(*) FROM cart_items WHERE id = ?", untouched)).isZero();
		assertThat(jdbcTemplate.queryForMap("SELECT recipe_id, meal_plan_slot_id, amount FROM cart_items WHERE id = ?",
				edited)).containsEntry("recipe_id", oldRecipe).containsEntry("meal_plan_slot_id", null)
				.satisfies(row -> assertThat(((BigDecimal) row.get("amount")).stripTrailingZeros())
						.isEqualTo(BigDecimal.valueOf(3)));
	}

	@Test
	void 장바구니_담기가_실패하면_식단표_칸_장바구니_횟수가_모두_그대로다() throws Exception {
		Long userId = createUser();
		Long porkId = pork(userId, 5000);
		Long oldPlan = completedPlan(userId, TODAY.plusDays(1), 1);
		Long oldSlot = slot(userId, oldPlan, TODAY.plusDays(1), porkId, 100, false);
		// 간장 9,999,999큰술 = 약 1.5억 ml라 장바구니 수량 한도(정수 7자리)를 넘어 담기가 INVALID_INPUT으로 실패한다
		given(mealPlanAiAdapter.writePlan(any())).willAnswer(stepsFor(BigDecimal.valueOf(9_999_999)));

		generate(userId, body(TODAY, "[\"DINNER\"]", true)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		assertThat(mealPlan(newestPlanId(userId))).containsEntry("status", "FAILED");
		assertThat(count("SELECT COUNT(*) FROM meal_plan_slots WHERE id = ?", oldSlot)).isEqualTo(1);
		assertThat(count("SELECT COUNT(*) FROM meal_plan_slots WHERE meal_plan_id = ?", newestPlanId(userId)))
				.isZero();
		assertThat(count("SELECT COUNT(*) FROM recipes WHERE user_id = ? AND source = 'MEAL_PLAN'", userId)).isZero();
		assertThat(count("SELECT COUNT(*) FROM cart_items WHERE user_id = ?", userId)).isZero();
		assertThat(count("SELECT COUNT(*) FROM usage_logs WHERE user_id = ?", userId)).isZero();
		assertThat(eventProperty("meal_plan_generate_failed", "error_code")).isEqualTo("INVALID_INPUT");
	}

	@Test
	void 냉장고_소금이_g이어도_AI_작은술_소금은_근사값으로_냉장고에_붙어_장바구니에_담지_않는다() throws Exception {
		// 계량 환산표에 소금 값이 없어도 식단표 장부용 근사값(MealPlanSeasoningDensity)으로 바꿔 붙인다(#707 c안)
		Long userId = createUser();
		pork(userId, 5000);
		Long saltId = fridgeItem(userId, "소금", "SEASONING", 500, "G");
		given(mealPlanAiAdapter.writePlan(any())).willAnswer(invocation -> {
			MealStepsRequest request = invocation.getArgument(0);
			return request.slots().stream()
					.map(slot -> new MealSteps(slot.date(), slot.mealType(), "밥과 곁들인다.",
							List.of("재료를 손질한다.", "소금으로 간해 익힌다."),
							List.of(new SlotIngredient(null, "소금", new BigDecimal("0.5"), RecipeUnit.TSP))))
					.toList();
		});

		generate(userId, body(TODAY, "[\"DINNER\"]", false)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		Long planId = newestPlanId(userId);
		assertThat(mealPlan(planId)).containsEntry("status", "COMPLETED").containsEntry("generated_days", 5);
		assertThat(count("""
				SELECT COUNT(*) FROM meal_plan_slots s JOIN recipe_ingredients i ON i.recipe_id = s.recipe_id
				WHERE s.meal_plan_id = ? AND i.name = '소금' AND i.ingredient_id = ?
				""", planId, saltId)).isEqualTo(5);
		assertThat(count("SELECT COUNT(*) FROM cart_items WHERE user_id = ? AND name = '소금'", userId)).isZero();
	}

	@Test
	void AI_양념이_냉장고에_없으면_레시피는_큰술_그대로_두고_장바구니에는_사전_단위_g으로_담는다() throws Exception {
		// 된장은 사전 단위가 g이고 계량 환산표 값이 없어 식단표 근사값(1.15)으로 1큰술 = 17.25g(근사 표시 없음, #707 12-09)
		Long userId = createUser();
		pork(userId, 5000);
		given(mealPlanAiAdapter.writePlan(any())).willAnswer(invocation -> {
			MealStepsRequest request = invocation.getArgument(0);
			return request.slots().stream()
					.map(slot -> new MealSteps(slot.date(), slot.mealType(), "밥과 곁들인다.",
							List.of("재료를 손질한다.", "된장을 풀어 익힌다."),
							List.of(new SlotIngredient(null, "된장", BigDecimal.ONE, RecipeUnit.TBSP))))
					.toList();
		});

		generate(userId, body(TODAY, "[\"DINNER\"]", false)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		Long planId = newestPlanId(userId);
		assertThat(jdbcTemplate.queryForList("""
				SELECT i.unit FROM meal_plan_slots s JOIN recipe_ingredients i ON i.recipe_id = s.recipe_id
				WHERE s.meal_plan_id = ? AND i.name = '된장'
				""", String.class, planId)).hasSize(5).containsOnly("TBSP");
		assertThat(jdbcTemplate.queryForList("SELECT unit, amount, approximate FROM cart_items WHERE user_id = ? AND name = '된장'",
				userId)).hasSize(5).allSatisfy(row -> {
					assertThat(row).containsEntry("unit", "G").containsEntry("approximate", false);
					assertThat((BigDecimal) row.get("amount")).isEqualByComparingTo("17.25");
				});
	}

	@Test
	void 첫_조리법_답이_작업_제한_시각_뒤에_오면_빠진_칸을_다시_묻지_않고_AI_TIMEOUT으로_실패한다() throws Exception {
		// 첫 답이 접수 + 120초 뒤에 오고 칸이 빠져 있으면, 다시 물어도 저장하지 못하므로 부르지 않는다(#707 B3)
		Long userId = createUser();
		pork(userId, 5000);
		Answer<List<MealSteps>> all = stepsFor(BigDecimal.ONE);
		given(mealPlanAiAdapter.writePlan(any())).willAnswer(invocation -> {
			clock.advance(Duration.ofSeconds(121));
			return all.answer(invocation).subList(0, 1);
		});

		generate(userId, body(TODAY, "[\"DINNER\"]", false)).andExpect(status().isAccepted());
		awaitMealPlanJobs();

		verify(mealPlanAiAdapter, times(1)).writePlan(any());
		assertThat(mealPlan(newestPlanId(userId))).containsEntry("status", "FAILED");
		assertThat(eventProperty("meal_plan_generate_failed", "error_code")).isEqualTo("AI_TIMEOUT");
	}
}
