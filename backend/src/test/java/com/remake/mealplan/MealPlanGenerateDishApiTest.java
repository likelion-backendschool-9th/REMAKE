package com.remake.mealplan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;

import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.mealplan.application.port.out.MealStepsAiPort.MealSteps;
import com.remake.mealplan.application.port.out.MealStepsAiPort.MealStepsRequest;
import com.remake.mealplan.application.port.out.MealStepsAiPort.Slot;
import com.remake.mealplan.domain.SlotIngredient;
import com.remake.recipe.domain.RecipeUnit;
import com.remake.support.IntegrationTestSupport;

/**
 * API 38 식단표 생성 중 서버가 요리를 고르는 규칙(#707): 공유 레시피 후보, 반복 비교(Q1), 조리 시간(Q4), AI 양념 배정(Q5).
 * 기본 시각 2026-03-04 10:00(서울), 일반 회원은 최대 5일.
 *
 * <p>실제 요리 목록(dishes.json)으로 고르고 조리법 AI만 가짜다. 고르는 요리는 씨앗(식단표 id)에 따라 바뀌므로,
 * 테스트마다 후보가 하나만 남게 냉장고를 정한다. 저녁 후보 중 냉장고 돼지고기로 만들 수 있는 것은 다섯 개다:
 * 제육덮밥·중화덮밥·제육볶음·삼겹살구이(돼지고기 필수, 고단백 2인분 300g)와 고추장찌개(돼지고기 곁재료, 100g).
 * 그래서 돼지고기 250g이면 고추장찌개만 나온다.
 */
class MealPlanGenerateDishApiTest extends IntegrationTestSupport {

	private static final String URL = "/api/v1/user/meal-plans/generate";
	private static final LocalDate TODAY = LocalDate.of(2026, 3, 4);

	// ---- 요청·준비 ----

	private void generate(Long userId, String purpose, boolean overwrite) throws Exception {
		mockMvc.perform(post(URL)
						.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"startDate":"%s","purpose":"%s","mealTypes":["DINNER"],"servings":2,"overwrite":%s}
								""".formatted(TODAY, purpose, overwrite)))
				.andExpect(status().isAccepted());
		awaitMealPlanJobs();
	}

	private Long fridgeItem(Long userId, String name, String categoryCode, int amount, String unit) {
		LocalDateTime now = LocalDateTime.now(clock);
		return jdbcTemplate.queryForObject("""
				INSERT INTO ingredients (user_id, category_id, name, storage, expiration_date, amount, initial_amount,
				                         unit, price, created_at, updated_at)
				VALUES (?, ?, ?, 'FRIDGE', ?, ?, ?, ?, NULL, ?, ?)
				RETURNING id
				""", Long.class, userId, categoryId(categoryCode), name, TODAY.plusDays(30), amount, amount, unit, now,
				now);
	}

	/** 조리법 AI 가짜: 요청한 칸마다 단계 2개·팁과 간장 1큰술. */
	private void aiWritesSteps() {
		given(mealPlanAiAdapter.writePlan(any())).willAnswer(invocation -> {
			MealStepsRequest request = invocation.getArgument(0);
			return request.slots().stream()
					.map(slot -> new MealSteps(slot.date(), slot.mealType(), "밥과 곁들인다.",
							List.of("재료를 손질한다.", "간장으로 간해 익힌다."),
							List.of(new SlotIngredient(null, "간장", BigDecimal.ONE, RecipeUnit.TBSP))))
					.toList();
		});
	}

	private MealStepsRequest stepsRequest() {
		ArgumentCaptor<MealStepsRequest> request = ArgumentCaptor.forClass(MealStepsRequest.class);
		verify(mealPlanAiAdapter).writePlan(request.capture());
		return request.getValue();
	}

	/** 완성된 식단표 하나(칸은 따로 넣는다). */
	private Long completedPlan(Long userId, LocalDate startDate, int days) {
		LocalDateTime now = LocalDateTime.now(clock);
		return jdbcTemplate.queryForObject("""
				INSERT INTO meal_plans (user_id, start_date, purpose, meal_types, servings, generated_days, status,
				                        created_at, updated_at)
				VALUES (?, ?, 'HIGH_PROTEIN', 'DINNER', 2, ?, 'COMPLETED', ?, ?)
				RETURNING id
				""", Long.class, userId, startDate, days, now, now);
	}

	/** 칸 하나. 레시피는 제목만 있다(반복 비교는 제목으로 요리 목록의 요리를 찾는다). */
	private void slot(Long userId, Long mealPlanId, LocalDate date, String mealType, String title, boolean cooked) {
		Long recipeId = createRecipe(userId);
		jdbcTemplate.update("UPDATE recipes SET title = ? WHERE id = ?", title, recipeId);
		LocalDateTime now = LocalDateTime.now(clock);
		jdbcTemplate.update("""
				INSERT INTO meal_plan_slots (meal_plan_id, slot_date, meal_type, recipe_id, cooked_at, created_at,
				                             updated_at)
				VALUES (?, ?, ?, ?, ?, ?, ?)
				""", mealPlanId, date, mealType, recipeId, cooked ? now : null, now, now);
	}

	private Long newestPlanId(Long userId) {
		return jdbcTemplate.queryForObject("SELECT MAX(id) FROM meal_plans WHERE user_id = ?", Long.class, userId);
	}

	/** 식단표 칸(날짜 순): 날짜·제목·조리 시간·칸 id·레시피 id. */
	private List<Map<String, Object>> slots(Long mealPlanId) {
		return jdbcTemplate.queryForList("""
				SELECT s.id, s.slot_date, s.recipe_id, r.title, r.cook_minutes
				FROM meal_plan_slots s JOIN recipes r ON r.id = s.recipe_id
				WHERE s.meal_plan_id = ? ORDER BY s.slot_date
				""", mealPlanId);
	}

	private String planStatus(Long mealPlanId) {
		return jdbcTemplate.queryForObject("SELECT status FROM meal_plans WHERE id = ?", String.class, mealPlanId);
	}

	// ---- 공유 레시피 후보 ----

	/** 다른 회원이 공유한 공개 레시피(저장 수 saves). */
	private void sharedRecipe(String title, int cookMinutes, int saves, String... ingredientNames) {
		Long author = createUser();
		LocalDateTime now = LocalDateTime.now(clock);
		Long recipeId = createRecipe(author);
		jdbcTemplate.update("UPDATE recipes SET title = ?, cook_minutes = ? WHERE id = ?", title, cookMinutes,
				recipeId);
		for (int i = 0; i < ingredientNames.length; i++) {
			jdbcTemplate.update("""
					INSERT INTO recipe_ingredients (recipe_id, name, amount, unit, sort_order, created_at)
					VALUES (?, ?, 100, 'G', ?, ?)
					""", recipeId, ingredientNames[i], i, now);
		}
		Long postId = jdbcTemplate.queryForObject("""
				INSERT INTO shared_recipes (recipe_id, title, image_key, status, created_at, updated_at)
				VALUES (?, '공유 글 제목', 'dish-test.jpg', 'VISIBLE', ?, ?) RETURNING id
				""", Long.class, recipeId, now, now);
		for (int i = 0; i < saves; i++) {
			jdbcTemplate.update("""
					INSERT INTO saved_recipes (user_id, recipe_id, shared_recipe_id, saved_at)
					VALUES (?, ?, ?, ?)
					""", createUser(), recipeId, postId, now);
		}
	}

	@Test
	void 냉장고와_겹치는_공유_레시피를_요리_후보로_골라_제목과_조리_시간을_그대로_쓴다() throws Exception {
		// 연근은 사전에는 있지만 요리 목록의 어느 요리에도 없다. 그래서 후보는 공유 레시피 하나뿐이다
		Long userId = createUser();
		Long lotusRoot = fridgeItem(userId, "연근", "VEGETABLE", 2000, "G");
		sharedRecipe("연근조림", 35, 3, "연근", "간장");
		aiWritesSteps();

		generate(userId, "BALANCED", false);

		Long planId = newestPlanId(userId);
		assertThat(planStatus(planId)).isEqualTo("COMPLETED");
		List<Map<String, Object>> slots = slots(planId);
		assertThat(slots).isNotEmpty().allSatisfy(slot -> assertThat(slot)
				.containsEntry("title", "연근조림").containsEntry("cook_minutes", 35));
		// 조리법 AI에도 공유 레시피 제목(공유 글 제목이 아님)과 레시피 조리 시간을 보낸다
		assertThat(stepsRequest().slots()).isNotEmpty().allSatisfy(slot -> {
			assertThat(slot.title()).isEqualTo("연근조림");
			assertThat(slot.minutes()).isEqualTo(35);
		});
		// 필수 재료 연근은 냉장고 연근에 이어진다
		assertThat(jdbcTemplate.queryForList("""
				SELECT i.ingredient_id FROM meal_plan_slots s JOIN recipe_ingredients i ON i.recipe_id = s.recipe_id
				WHERE s.meal_plan_id = ? AND i.name = '연근'
				""", Long.class, planId)).hasSize(slots.size()).containsOnly(lotusRoot);
	}

	// ---- 반복 비교(Q1) ----

	@Test
	void 직전_이틀_칸과_남기는_요리_완료_칸의_요리는_다른_후보가_있으면_고르지_않는다() throws Exception {
		// 돼지고기 300g으로 만들 수 있는 다섯 요리 중 넷을 이미 정해진 칸에 둔다.
		// 사흘 전 칸(제육볶음)은 비교 범위 밖이라 남은 후보가 된다
		Long userId = createUser();
		fridgeItem(userId, "돼지고기", "MEAT", 300, "G");
		Long past = completedPlan(userId, TODAY.minusDays(3), 3);
		slot(userId, past, TODAY.minusDays(3), "DINNER", "제육볶음", false);
		slot(userId, past, TODAY.minusDays(2), "DINNER", "고추장찌개", false);
		slot(userId, past, TODAY.minusDays(1), "LUNCH", "중화덮밥", false);
		slot(userId, past, TODAY.minusDays(1), "DINNER", "제육덮밥", false);
		// 오늘 저녁 칸은 요리를 마쳐 덮어써도 남는다
		Long current = completedPlan(userId, TODAY, 1);
		slot(userId, current, TODAY, "DINNER", "삼겹살구이", true);
		aiWritesSteps();

		generate(userId, "HIGH_PROTEIN", true);

		Long planId = newestPlanId(userId);
		assertThat(planStatus(planId)).isEqualTo("COMPLETED");
		// 첫 새 칸(내일 저녁)은 남은 후보 제육볶음이고, 돼지고기 300g을 다 써서 다음 날은 만들지 못한다
		assertThat(slots(planId)).singleElement().satisfies(slot -> assertThat(slot)
				.containsEntry("slot_date", Date.valueOf(TODAY.plusDays(1)))
				.containsEntry("title", "제육볶음"));
	}

	/**
	 * 균형 식단(2인분 저녁)에서 고추장찌개만 이틀 나오는 냉장고: 돼지고기 150g 두 줄. 돼지고기가 필수인 요리는 한 줄에서 200g이 필요해
	 * 못 고르고, 곁재료로 쓰는 고추장찌개(100g)를 줄마다 하루씩 고른다. 고단백은 곁재료에만 단백질이 있는 고추장찌개를 고르지 않는다(#707 B1).
	 */
	private void porkOnlyAsSide(Long userId) {
		fridgeItem(userId, "돼지고기", "MEAT", 150, "G");
		fridgeItem(userId, "돼지고기", "MEAT", 150, "G");
	}

	// ---- 조리 시간(Q4) ----

	@Test
	void 칸_레시피의_조리_시간은_요리_목록_값이다() throws Exception {
		// 균형 식단, 돼지고기 150g 두 줄이면 고추장찌개(요리 목록 25분)만 나온다. 조리법 AI 응답에는 조리 시간 칸이 없다
		Long userId = createUser();
		porkOnlyAsSide(userId);
		aiWritesSteps();

		generate(userId, "BALANCED", false);

		Long planId = newestPlanId(userId);
		assertThat(slots(planId)).hasSize(2).allSatisfy(slot -> assertThat(slot)
				.containsEntry("title", "고추장찌개").containsEntry("cook_minutes", 25));
		assertThat(stepsRequest().slots()).extracting(Slot::minutes).containsOnly(25);
	}

	// ---- AI 양념 배정(Q5) ----

	/** 그 식단표 칸 레시피의 간장 줄이 이어진 냉장고 재료 id(날짜 순, 이어지지 않았으면 null). */
	private List<Long> soySauceLinks(Long mealPlanId) {
		return jdbcTemplate.queryForList("""
				SELECT i.ingredient_id FROM meal_plan_slots s JOIN recipe_ingredients i ON i.recipe_id = s.recipe_id
				WHERE s.meal_plan_id = ? AND i.name = '간장' ORDER BY s.slot_date
				""", Long.class, mealPlanId);
	}

	private List<Long> soySauceCartSlots(Long userId) {
		return jdbcTemplate.queryForList("SELECT meal_plan_slot_id FROM cart_items WHERE user_id = ? AND name = '간장'",
				Long.class, userId);
	}

	@Test
	void AI_양념이_냉장고_양념에_넉넉하면_이어지고_장바구니에_담기지_않는다() throws Exception {
		// 고추장찌개 이틀, 칸마다 AI가 간장 1큰술(15ml)
		Long userId = createUser();
		porkOnlyAsSide(userId);
		Long soySauce = fridgeItem(userId, "간장", "SEASONING", 500, "ML");
		aiWritesSteps();

		generate(userId, "BALANCED", false);

		Long planId = newestPlanId(userId);
		assertThat(slots(planId)).hasSize(2);
		assertThat(soySauceLinks(planId)).containsExactly(soySauce, soySauce);
		assertThat(soySauceCartSlots(userId)).isEmpty();
		// 냉장고 간장은 조리법 AI에 "가진 양념"으로 간다
		assertThat(stepsRequest().pantry()).contains("간장");
	}

	@Test
	void AI_양념이_냉장고_양념보다_많아지면_모자란_칸의_양념만_장바구니에_담긴다() throws Exception {
		// 고추장찌개 이틀. 간장 20ml: 첫날 1큰술(15ml)은 냉장고에서, 둘째 날은 5ml만 남아 사야 한다
		Long userId = createUser();
		porkOnlyAsSide(userId);
		Long soySauce = fridgeItem(userId, "간장", "SEASONING", 20, "ML");
		aiWritesSteps();

		generate(userId, "BALANCED", false);

		Long planId = newestPlanId(userId);
		List<Map<String, Object>> slots = slots(planId);
		assertThat(slots).hasSize(2);
		assertThat(soySauceLinks(planId)).containsExactly(soySauce, null);
		assertThat(soySauceCartSlots(userId)).containsExactly((Long) slots.get(1).get("id"));
	}
}
