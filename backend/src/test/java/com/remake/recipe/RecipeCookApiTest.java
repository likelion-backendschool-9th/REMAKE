package com.remake.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.recipe.application.port.out.SaveRecipePort;
import com.remake.recipe.domain.Recipe;
import com.remake.recipe.domain.RecipeIngredient;
import com.remake.recipe.domain.RecipeSource;
import com.remake.recipe.domain.RecipeUnit;
import com.remake.support.IntegrationTestSupport;

// API 31 요리 후 차감 미리보기, API 32 요리 완료(#77, #63). 기본 시각 2026-03-04 10:00(서울)
class RecipeCookApiTest extends IntegrationTestSupport {

	private static final String URL = "/api/v1/user/recipes/";
	private static final LocalDate TODAY = LocalDate.of(2026, 3, 4);

	@Autowired
	private SaveRecipePort saveRecipePort;

	private Long userId;

	@BeforeEach
	void setUp() {
		userId = createUser();
	}

	private Long recipe(Long owner, RecipeIngredient... ingredients) {
		return transactionTemplate.execute(status -> saveRecipePort.save(Recipe.create(owner, RecipeSource.QUICK,
				"요리", 2, 20, null, null, List.of(ingredients), List.of("만든다.")))).id();
	}

	private static RecipeIngredient line(String name, String amount, RecipeUnit unit) {
		return new RecipeIngredient(null, name, amount == null ? null : new BigDecimal(amount), unit);
	}

	private Long ingredient(Long owner, String name, String amount, String unit, LocalDate expiry) {
		return ingredient(owner, "VEGETABLE", name, amount, unit, expiry);
	}

	private Long ingredient(Long owner, String category, String name, String amount, String unit, LocalDate expiry) {
		LocalDateTime now = LocalDateTime.now(clock);
		return jdbcTemplate.queryForObject("""
				INSERT INTO ingredients (user_id, category_id, name, storage, expiration_date, amount, initial_amount,
				                         unit, created_at, updated_at)
				VALUES (?, ?, ?, 'FRIDGE', ?, ?, ?, ?, ?, ?)
				RETURNING id
				""", Long.class, owner, categoryId(category), name, expiry, new BigDecimal(amount),
				new BigDecimal(amount), unit, now, now);
	}

	private BigDecimal amountOf(Long ingredientId) {
		List<BigDecimal> rows = jdbcTemplate.queryForList("SELECT amount FROM ingredients WHERE id = ?",
				BigDecimal.class, ingredientId);
		return rows.isEmpty() ? null : rows.getFirst();
	}

	private ResultActions preview(Long recipeId) throws Exception {
		return mockMvc.perform(get(URL + recipeId + "/cook-preview")
				.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId));
	}

	private ResultActions cook(Long recipeId, String body) throws Exception {
		return mockMvc.perform(post(URL + recipeId + "/cook")
				.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId)
				.contentType(MediaType.APPLICATION_JSON)
				.content(body));
	}

	private String cookCompletedProperties() {
		awaitEventWrites();
		return jdbcTemplate.queryForObject(
				"SELECT properties::text FROM events WHERE event_name = 'cook_completed' AND user_id = ?", String.class,
				userId);
	}

	private Long mealSlot(Long owner, Long recipeId, LocalDate date) {
		LocalDateTime now = LocalDateTime.now(clock);
		Long planId = jdbcTemplate.queryForObject("""
				INSERT INTO meal_plans (user_id, start_date, meal_types, servings, generated_days, status, created_at, updated_at)
				VALUES (?, ?, 'LUNCH', 1, 1, 'COMPLETED', ?, ?) RETURNING id
				""", Long.class, owner, date, now, now);
		return jdbcTemplate.queryForObject("""
				INSERT INTO meal_plan_slots (meal_plan_id, slot_date, meal_type, recipe_id, created_at, updated_at)
				VALUES (?, ?, 'LUNCH', ?, ?, ?) RETURNING id
				""", Long.class, planId, date, recipeId, now, now);
	}

	private LocalDateTime cookedAt(Long slotId) {
		return jdbcTemplate.queryForObject("SELECT cooked_at FROM meal_plan_slots WHERE id = ?", LocalDateTime.class,
				slotId);
	}

	@Test
	void 미리보기는_같은_종류만_냉장고_단위로_바꾸고_못_바꾸면_양을_비운다() throws Exception {
		Long recipeId = recipe(userId,
				line("양파", "1", RecipeUnit.EA),
				line("돼지고기", "150", RecipeUnit.G),
				line("간장", "2", RecipeUnit.TBSP),
				line("우유", "300", RecipeUnit.ML),
				line("대파", "1", RecipeUnit.EA),
				line("물", "200", RecipeUnit.ML),
				line("소금", null, RecipeUnit.TO_TASTE),
				line("후추", "1", RecipeUnit.PINCH),
				line("버섯", "100", RecipeUnit.G));
		ingredient(userId, "양파", "3", "EA", TODAY.plusDays(10));
		Long soonOnion = ingredient(userId, "양파", "2", "EA", TODAY.plusDays(2));
		ingredient(userId, "양파", "5", "EA", TODAY.minusDays(1)); // 소비기한 지남
		Long pork = ingredient(userId, "MEAT", "돼지고기", "0.1", "KG", TODAY.plusDays(3));
		Long soy = ingredient(userId, "SEASONING", "간장", "500", "ML", TODAY.plusDays(100));
		Long milk = ingredient(userId, "DAIRY_EGG", "우유", "1", "L", TODAY);
		Long greenOnion = ingredient(userId, "대파", "2", "BUNCH", TODAY.plusDays(5));
		ingredient(createUser(), "버섯", "500", "G", TODAY.plusDays(5)); // 다른 사람 냉장고

		preview(recipeId).andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(5))
				// 같은 이름이면 소비기한이 가장 빠른 것(지난 것은 뺌)
				.andExpect(jsonPath("$.items[0].ingredientId").value(soonOnion))
				.andExpect(jsonPath("$.items[0].categoryCode").value("VEGETABLE"))
				.andExpect(jsonPath("$.items[0].amount").value(1))
				.andExpect(jsonPath("$.items[0].unit").value("EA"))
				.andExpect(jsonPath("$.items[0].remainingAmount").value(2))
				.andExpect(jsonPath("$.items[0].approximate").value(false))
				.andExpect(jsonPath("$.items[0].imageUrl").isNotEmpty())
				// 150g → 0.15kg인데 남은 양 0.1kg까지만
				.andExpect(jsonPath("$.items[1].ingredientId").value(pork))
				.andExpect(jsonPath("$.items[1].categoryCode").value("MEAT"))
				.andExpect(jsonPath("$.items[1].amount").value(0.1))
				.andExpect(jsonPath("$.items[1].unit").value("KG"))
				.andExpect(jsonPath("$.items[1].approximate").value(false))
				// 2큰술 → 30ml
				.andExpect(jsonPath("$.items[2].ingredientId").value(soy))
				.andExpect(jsonPath("$.items[2].categoryCode").value("SEASONING"))
				.andExpect(jsonPath("$.items[2].amount").value(30))
				.andExpect(jsonPath("$.items[2].approximate").value(false))
				// 300ml → 0.3L, 소비기한 오늘(D-DAY)은 쓸 수 있음
				.andExpect(jsonPath("$.items[3].ingredientId").value(milk))
				.andExpect(jsonPath("$.items[3].categoryCode").value("DAIRY_EGG"))
				.andExpect(jsonPath("$.items[3].amount").value(0.3))
				.andExpect(jsonPath("$.items[3].unit").value("L"))
				.andExpect(jsonPath("$.items[3].approximate").value(false))
				// 1개 ↔ 단: 종류가 달라 사용자가 정함
				.andExpect(jsonPath("$.items[4].ingredientId").value(greenOnion))
				.andExpect(jsonPath("$.items[4].categoryCode").value("VEGETABLE"))
				.andExpect(jsonPath("$.items[4].amount").doesNotExist())
				.andExpect(jsonPath("$.items[4].unit").value("BUNCH"))
				.andExpect(jsonPath("$.items[4].approximate").value(false));
	}

	@Test
	void 미리보기_그림은_냉장고_재료에_저장한_이미지이고_없으면_카테고리_이미지다() throws Exception {
		Long recipeId = recipe(userId, line("양파", "1", RecipeUnit.EA), line("대파", "1", RecipeUnit.BUNCH));
		Long onion = ingredient(userId, "양파", "3", "EA", TODAY.plusDays(2));
		Long greenOnion = ingredient(userId, "대파", "2", "BUNCH", TODAY.plusDays(5));
		// 등록 때 저장한 스냅샷(#542)을 그대로 쓴다. 대파는 스냅샷이 없어 카테고리 이미지다
		jdbcTemplate.update("UPDATE ingredients SET image_url = '/images/ingredients/onion.webp' WHERE id = ?", onion);

		preview(recipeId).andExpect(status().isOk())
				.andExpect(jsonPath("$.items[?(@.ingredientId == " + onion + ")].imageUrl")
						.value("/images/ingredients/onion.webp"))
				.andExpect(jsonPath("$.items[?(@.ingredientId == " + greenOnion + ")].imageUrl")
						.value("/images/categories/vegetable.png"));
	}

	@Test
	void 같은_냉장고_재료에_두_줄이_걸리면_양을_더한다() throws Exception {
		Long recipeId = recipe(userId, line("양파", "1", RecipeUnit.EA), line("양파", "2", RecipeUnit.EA),
				line("버터", "1", RecipeUnit.TBSP), line("버터", "1", RecipeUnit.EA));
		ingredient(userId, "양파", "5", "EA", TODAY.plusDays(3));
		ingredient(userId, "버터", "200", "G", TODAY.plusDays(3));

		preview(recipeId).andExpect(jsonPath("$.items.length()").value(2))
				.andExpect(jsonPath("$.items[0].amount").value(3))
				.andExpect(jsonPath("$.items[0].approximate").value(false))
				// 1큰술(부피)·1개 모두 g으로 못 바꿈
				.andExpect(jsonPath("$.items[1].amount").doesNotExist())
				.andExpect(jsonPath("$.items[1].approximate").value(false));
	}

	@Test
	void 같은_이름_행이_여러_개면_환산_가능한_행을_소비기한이_빠른_순으로_고른다() throws Exception {
		Long recipeId = recipe(userId, line("콩나물", "200", RecipeUnit.G), line("대파", "1", RecipeUnit.EA));
		ingredient(userId, "콩나물", "400", "G", TODAY.minusDays(1)); // 만료라 제외
		ingredient(userId, "콩나물", "2", "PACK", TODAY.plusDays(1)); // 기한이 더 빠르지만 G로 환산 불가
		Long soonGramBeanSprout = ingredient(userId, "콩나물", "300", "G", TODAY.plusDays(3));
		ingredient(userId, "콩나물", "500", "G", TODAY.plusDays(6));
		Long soonGreenOnion = ingredient(userId, "대파", "2", "BUNCH", TODAY.plusDays(2));
		ingredient(userId, "대파", "1", "BUNCH", TODAY.plusDays(5));

		preview(recipeId).andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(2))
				// PACK이 더 임박해도 G로 환산되는 행 중 가장 빠른 것을 고른다(#588)
				.andExpect(jsonPath("$.items[0].ingredientId").value(soonGramBeanSprout))
				.andExpect(jsonPath("$.items[0].amount").value(200))
				.andExpect(jsonPath("$.items[0].unit").value("G"))
				.andExpect(jsonPath("$.items[0].approximate").value(false))
				// 환산 가능한 행이 하나도 없으면 소비기한이 가장 빠른 행에 양을 비운다
				.andExpect(jsonPath("$.items[1].ingredientId").value(soonGreenOnion))
				.andExpect(jsonPath("$.items[1].amount").doesNotExist())
				.andExpect(jsonPath("$.items[1].unit").value("BUNCH"))
				.andExpect(jsonPath("$.items[1].approximate").value(false));
	}

	@Test
	void 소비기한이_같은_묶음은_냉장고_목록처럼_한_줄로_보고_합계까지_먼저_넣은_것부터_뺀다() throws Exception {
		// 냉장고 목록 한 줄 = 참기름 20ml(15 + 5, #614). 미리보기 남은 양도 20이고, 대표 id(먼저 넣은 행)로 온다
		Long recipeId = recipe(userId, line("참기름", "1", RecipeUnit.TBSP));
		Long first = ingredient(userId, "참기름", "15", "ML", TODAY.plusDays(30));
		Long second = ingredient(userId, "참기름", "5", "ML", TODAY.plusDays(30));

		preview(recipeId).andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].ingredientId").value(first))
				.andExpect(jsonPath("$.items[0].amount").value(15))
				.andExpect(jsonPath("$.items[0].remainingAmount").value(20));

		// 묶음 합계를 넘으면 묶음 남은 양으로 거절한다
		cook(recipeId, "{\"items\":[{\"ingredientId\":%d,\"amount\":21}]}".formatted(first))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INSUFFICIENT_QUANTITY"))
				.andExpect(jsonPath("$.details.remaining").value(20));
		// 같은 묶음을 원본 id 두 개로 보내면 한 재료를 두 번 보낸 것과 같다
		cook(recipeId, "{\"items\":[{\"ingredientId\":%d,\"amount\":1},{\"ingredientId\":%d,\"amount\":1}]}"
				.formatted(first, second))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COOK_ITEM_INVALID"));

		cook(recipeId, "{\"items\":[{\"ingredientId\":%d,\"amount\":18}]}".formatted(first))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.deductedCount").value(1));

		// 먼저 넣은 15ml를 다 쓰고 나중 것에서 3ml를 뺀다. 기록은 원본마다, 사용 이벤트는 재료 한 줄에 한 번
		assertThat(amountOf(first)).isNull();
		assertThat(amountOf(second)).isEqualByComparingTo("2");
		assertThat(jdbcTemplate.queryForList(
				"SELECT amount FROM ingredient_logs WHERE user_id = ? AND type = 'USED' ORDER BY id", BigDecimal.class,
				userId)).usingElementComparator(BigDecimal::compareTo)
				.containsExactly(new BigDecimal("15"), new BigDecimal("3"));
		assertThat(cookCompletedProperties()).contains("\"deducted_count\": 1", "\"adjusted_count\": 1");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT count(*) FROM events WHERE event_name = 'ingredient_used' AND user_id = ?", Integer.class,
				userId)).isEqualTo(1);
	}

	@Test
	void 묶음의_나중_원본_id로_보내도_묶음에서_뺀다() throws Exception {
		Long recipeId = recipe(userId, line("참기름", "1", RecipeUnit.TBSP));
		Long first = ingredient(userId, "참기름", "15", "ML", TODAY.plusDays(30));
		Long second = ingredient(userId, "참기름", "5", "ML", TODAY.plusDays(30));

		// 미리보기 양(15)과 같아 조정한 재료로 세지 않는다
		cook(recipeId, "{\"items\":[{\"ingredientId\":%d,\"amount\":15}]}".formatted(second))
				.andExpect(status().isOk());

		assertThat(amountOf(first)).isNull();
		assertThat(amountOf(second)).isEqualByComparingTo("5");
		assertThat(cookCompletedProperties()).contains("\"adjusted_count\": 0");
	}

	@Test
	void 환산표에_있는_재료의_부피와_무게는_근사_환산하고_없으면_양을_비운다() throws Exception {
		// V48 기준: 고춧가루 0.5 g/ml(1큰술=7.5g), 다진마늘 0.8 g/ml(1큰술=12g, 1작은술=4g)
		Long recipeId = recipe(userId,
				line("고춧가루", "1", RecipeUnit.TBSP),
				line("다진마늘", "1", RecipeUnit.TBSP),
				line("다진마늘", "1", RecipeUnit.TSP),
				line("버터", "1", RecipeUnit.TBSP));
		ingredient(userId, "고춧가루", "1", "PACK", TODAY.plusDays(1)); // 환산 불가라 G 행 우선
		Long chili = ingredient(userId, "고춧가루", "500", "G", TODAY.plusDays(10));
		Long garlic = ingredient(userId, "다진마늘", "200", "G", TODAY.plusDays(10));
		Long butter = ingredient(userId, "버터", "200", "G", TODAY.plusDays(10)); // 환산표 없음

		preview(recipeId).andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(3))
				.andExpect(jsonPath("$.items[0].ingredientId").value(chili))
				.andExpect(jsonPath("$.items[0].amount").value(7.5))
				.andExpect(jsonPath("$.items[0].unit").value("G"))
				.andExpect(jsonPath("$.items[0].approximate").value(true))
				.andExpect(jsonPath("$.items[1].ingredientId").value(garlic))
				.andExpect(jsonPath("$.items[1].amount").value(16))
				.andExpect(jsonPath("$.items[1].unit").value("G"))
				.andExpect(jsonPath("$.items[1].approximate").value(true))
				.andExpect(jsonPath("$.items[2].ingredientId").value(butter))
				.andExpect(jsonPath("$.items[2].amount").doesNotExist())
				.andExpect(jsonPath("$.items[2].unit").value("G"))
				.andExpect(jsonPath("$.items[2].approximate").value(false));

		// 근사 예정량(고춧가루 7.5g) 그대로 차감하면 adjusted_count에 잡히지 않고, 고친 다진마늘(20g)만 1건 잡힌다
		cook(recipeId, """
				{"items":[{"ingredientId":%d,"amount":7.5},{"ingredientId":%d,"amount":20}]}
				""".formatted(chili, garlic))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.deductedCount").value(2));
		assertThat(amountOf(chili)).isEqualByComparingTo("492.5");
		assertThat(amountOf(garlic)).isEqualByComparingTo("180");
		assertThat(cookCompletedProperties()).contains("\"deducted_count\": 2", "\"adjusted_count\": 1");
	}

	@Test
	void 요리_완료는_체크한_재료만_빼고_다_쓴_재료는_지우고_이벤트를_남긴다() throws Exception {
		Long recipeId = recipe(userId, line("양파", "1", RecipeUnit.EA), line("간장", "2", RecipeUnit.TBSP),
				line("대파", "1", RecipeUnit.EA));
		Long onion = ingredient(userId, "양파", "1", "EA", TODAY.plusDays(3));
		Long soy = ingredient(userId, "간장", "500", "ML", TODAY.plusDays(30));
		Long greenOnion = ingredient(userId, "대파", "2", "BUNCH", TODAY.plusDays(3));

		cook(recipeId, """
				{"items":[{"ingredientId":%d,"amount":1},{"ingredientId":%d,"amount":45}]}
				""".formatted(onion, soy))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.deductedCount").value(2));

		assertThat(amountOf(onion)).isNull();
		assertThat(amountOf(soy)).isEqualByComparingTo("455");
		assertThat(amountOf(greenOnion)).isEqualByComparingTo("2");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT count(*) FROM ingredient_logs WHERE user_id = ? AND type = 'USED'", Integer.class, userId))
				.isEqualTo(2);
		// 양파는 미리보기 양(1) 그대로, 간장은 30 대신 45
		assertThat(cookCompletedProperties()).contains("\"recipe_id\": " + recipeId, "\"deducted_count\": 2",
				"\"adjusted_count\": 1", "\"from_meal_plan\": false");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT count(*) FROM events WHERE event_name = 'ingredient_used' AND user_id = ?", Integer.class,
				userId)).isEqualTo(2);
	}

	@Test
	void 아무것도_체크하지_않아도_요리를_완료한다() throws Exception {
		Long recipeId = recipe(userId, line("양파", "1", RecipeUnit.EA));

		cook(recipeId, "{\"items\":[]}").andExpect(status().isOk()).andExpect(jsonPath("$.deductedCount").value(0));
		assertThat(cookCompletedProperties()).contains("\"deducted_count\": 0", "\"adjusted_count\": 0");
	}

	@Test
	void 잘못된_재료가_하나라도_있으면_아무것도_빼지_않는다() throws Exception {
		Long recipeId = recipe(userId, line("양파", "1", RecipeUnit.EA));
		Long onion = ingredient(userId, "양파", "3", "EA", TODAY.plusDays(3));
		Long garlic = ingredient(userId, "마늘", "2", "EA", TODAY.plusDays(3));
		Long others = ingredient(createUser(), "양파", "3", "EA", TODAY.plusDays(3));

		cook(recipeId, "{\"items\":[{\"ingredientId\":%d,\"amount\":0}]}".formatted(onion))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COOK_ITEM_INVALID"));
		cook(recipeId, "{\"items\":[{\"ingredientId\":%d,\"amount\":1},{\"ingredientId\":%d,\"amount\":1}]}"
				.formatted(onion, onion))
				.andExpect(jsonPath("$.code").value("COOK_ITEM_INVALID"));
		cook(recipeId, "{\"items\":[{\"ingredientId\":%d,\"amount\":1},{\"ingredientId\":%d,\"amount\":1}]}"
				.formatted(onion, others))
				.andExpect(jsonPath("$.code").value("COOK_ITEM_INVALID"));
		// 마늘이 모자라 실패하면 앞에서 뺀 양파도 되돌린다
		cook(recipeId, "{\"items\":[{\"ingredientId\":%d,\"amount\":1},{\"ingredientId\":%d,\"amount\":3}]}"
				.formatted(onion, garlic))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INSUFFICIENT_QUANTITY"));
		cook(recipeId, "{}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));

		assertThat(amountOf(onion)).isEqualByComparingTo("3");
		assertThat(amountOf(garlic)).isEqualByComparingTo("2");
		assertThat(amountOf(others)).isEqualByComparingTo("3");
	}

	@Test
	void 볼_수_없는_레시피는_RECIPE_NOT_FOUND이고_저장한_남의_레시피는_된다() throws Exception {
		Long others = recipe(createUser(), line("양파", "1", RecipeUnit.EA));
		Long onion = ingredient(userId, "양파", "3", "EA", TODAY.plusDays(3));

		preview(others).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RECIPE_NOT_FOUND"));
		cook(others, "{\"items\":[]}").andExpect(status().isNotFound());

		jdbcTemplate.update("INSERT INTO saved_recipes (user_id, recipe_id, is_favorite, saved_at) VALUES (?, ?, false, ?)",
				userId, others, LocalDateTime.now(clock));
		// 남의 레시피라도 내 냉장고 재료와 이름으로 짝짓는다
		preview(others).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].ingredientId").value(onion));
	}

	@Test
	void 오늘_식단_칸에서_요리하면_그_칸만_요리_완료로_표시한다() throws Exception {
		Long recipeId = recipe(userId, line("양파", "1", RecipeUnit.EA));
		Long todaySlot = mealSlot(userId, recipeId, TODAY);
		Long tomorrowSlot = mealSlot(userId, recipeId, TODAY.plusDays(1));

		cook(recipeId, "{\"items\":[],\"mealPlanSlotId\":%d}".formatted(todaySlot)).andExpect(status().isOk());
		assertThat(cookedAt(todaySlot)).isEqualTo(LocalDateTime.now(clock));
		assertThat(cookCompletedProperties()).contains("\"from_meal_plan\": true");

		cook(recipeId, "{\"items\":[],\"mealPlanSlotId\":%d}".formatted(tomorrowSlot)).andExpect(status().isOk());
		assertThat(cookedAt(tomorrowSlot)).isNull();
	}

	@Test
	void 칸이_없거나_다른_레시피의_칸이면_칸_표시만_건너뛰고_차감은_한다() throws Exception {
		Long recipeId = recipe(userId, line("양파", "1", RecipeUnit.EA));
		Long otherRecipe = recipe(userId, line("마늘", "1", RecipeUnit.EA));
		Long onion = ingredient(userId, "양파", "5", "EA", TODAY.plusDays(3));
		Long otherUser = createUser();
		Long othersSlot = mealSlot(otherUser, recipe(otherUser, line("양파", "1", RecipeUnit.EA)), TODAY);
		Long otherRecipeSlot = mealSlot(userId, otherRecipe, TODAY);

		Long deletedSlot = mealSlot(userId, recipeId, TODAY);
		jdbcTemplate.update("DELETE FROM meal_plan_slots WHERE id = ?", deletedSlot);

		// 다른 회원의 칸, 다른 레시피로 바뀐 칸(교체), 지워진 칸(삭제·덮어쓰기): 요리 완료는 성공하고 칸만 표시하지 않는다
		for (Long slot : List.of(othersSlot, otherRecipeSlot, deletedSlot)) {
			cook(recipeId, "{\"items\":[{\"ingredientId\":%d,\"amount\":1}],\"mealPlanSlotId\":%d}"
					.formatted(onion, slot))
					.andExpect(status().isOk()).andExpect(jsonPath("$.deductedCount").value(1));
		}
		// 세 번 모두 1개씩 뺐다
		assertThat(amountOf(onion)).isEqualByComparingTo("2");
		assertThat(cookedAt(othersSlot)).isNull();
		assertThat(cookedAt(otherRecipeSlot)).isNull();
	}

	@Test
	void 같은_재료로_요리_완료를_동시에_보내도_두_번_모두_차감된다() throws Exception {
		// #192 AI-53·COM-52: 동시에 두 번 보내면 둘 다 200이고 기록은 2건인데 수량은 1회분만 줄던 문제.
		// 경합이라 한 번에 안 걸릴 수 있어 여러 번 돌린다.
		Long recipeId = recipe(userId, line("양파", "3", RecipeUnit.EA));
		for (int round = 0; round < 8; round++) {
			// 라운드마다 소비기한을 달리해 앞 라운드에 남은 양파와 한 묶음(#614)이 되지 않게 한다
			Long onion = ingredient(userId, "양파", "10", "EA", TODAY.plusDays(5 + round));
			String body = "{\"items\":[{\"ingredientId\":" + onion + ",\"amount\":3}]}";
			CountDownLatch start = new CountDownLatch(1);
			Callable<Integer> action = () -> {
				start.await(10, TimeUnit.SECONDS);
				return cook(recipeId, body).andReturn().getResponse().getStatus();
			};
			try (var executor = Executors.newFixedThreadPool(2)) {
				var first = executor.submit(action);
				var second = executor.submit(action);
				start.countDown();
				assertThat(List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS)))
						.as("round %d", round).containsOnly(200);
			}
			assertThat(amountOf(onion)).as("round %d: 10 - 3 - 3", round).isEqualByComparingTo("4");
			assertThat(jdbcTemplate.queryForObject(
					"SELECT count(*) FROM ingredient_logs WHERE ingredient_id = ? AND type = 'USED'", Integer.class, onion))
					.as("round %d", round).isEqualTo(2);
		}
	}
}
