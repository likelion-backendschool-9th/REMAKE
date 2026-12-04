package com.remake.mealplan.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.recipe.domain.RecipeUnit;

class MealPlanMainPortionTest {

	private static final LocalDate EXPIRY = LocalDate.of(2026, 3, 10);

	private static FridgeStock stock(long id, String name, String amount, IngredientUnit unit,
			IngredientCategoryCode category) {
		return new FridgeStock(id, name, new BigDecimal(amount), unit, EXPIRY, category);
	}

	private static final FridgeStock PORK = stock(1L, "돼지고기", "600", IngredientUnit.G, IngredientCategoryCode.MEAT);
	private static final FridgeStock EGG = stock(2L, "달걀", "10", IngredientUnit.EA, IngredientCategoryCode.DAIRY_EGG);
	private static final FridgeStock TOFU = stock(3L, "두부", "1", IngredientUnit.EA, IngredientCategoryCode.BEAN_TOFU);
	private static final FridgeStock KIMCHI = stock(4L, "김치", "500", IngredientUnit.G, IngredientCategoryCode.SIDE_DISH);
	private static final FridgeStock ONION = stock(5L, "양파", "3", IngredientUnit.EA, IngredientCategoryCode.VEGETABLE);
	private static final Map<Long, FridgeStock> FRIDGE = Map.of(1L, PORK, 2L, EGG, 3L, TOFU, 4L, KIMCHI, 5L, ONION);

	@Test
	void 한_끼_주재료_양은_1인분_최소량에_인분을_곱하고_끼니_수는_남은_양을_나눠_내린다() {
		assertThat(MealPlanMainPortion.perMeal(PORK, 3)).contains(new BigDecimal("300"));
		assertThat(MealPlanMainPortion.mealsPossible(PORK, 3)).contains(2);
		assertThat(MealPlanMainPortion.mealsPossible(EGG, 3)).contains(3);
		assertThat(MealPlanMainPortion.perMeal(TOFU, 3)).contains(new BigDecimal("0.9"));
		assertThat(MealPlanMainPortion.mealsPossible(TOFU, 4)).contains(0);
		assertThat(MealPlanMainPortion.mealsPossible(KIMCHI, 3)).contains(1);
		assertThat(MealPlanMainPortion.mealsPossible(PORK, 1)).contains(6);
	}

	@Test
	void kg_고기는_kg로_계산하고_팩_고기나_채소는_최소량을_정하지_않는다() {
		FridgeStock beefKg = stock(6L, "소고기", "1.2", IngredientUnit.KG, IngredientCategoryCode.MEAT);
		FridgeStock porkPack = stock(7L, "돼지고기", "2", IngredientUnit.PACK, IngredientCategoryCode.MEAT);

		assertThat(MealPlanMainPortion.perMeal(beefKg, 4)).contains(new BigDecimal("0.4"));
		assertThat(MealPlanMainPortion.mealsPossible(beefKg, 4)).contains(3);
		assertThat(MealPlanMainPortion.perMeal(porkPack, 2)).isEmpty();
		assertThat(MealPlanMainPortion.perMeal(ONION, 2)).isEmpty();
	}

	@Test
	void 카테고리를_모르면_이름으로_고기를_알아본다() {
		FridgeStock unknown = new FridgeStock(8L, "닭가슴살", new BigDecimal("400"), IngredientUnit.G, EXPIRY);

		assertThat(MealPlanMainPortion.perMeal(unknown, 2)).contains(new BigDecimal("200"));
	}

	@Test
	void 칸은_최소량을_정할_수_있는_냉장고_재료_중_하나라도_인분만큼_쓰면_지킨_것이다() {
		// 3인분 김치찌개: 돼지고기는 곁재료로 적지만 김치가 300G라 지킨 것
		assertThat(MealPlanMainPortion.meets(List.of(
				new SlotIngredient(4L, "김치", new BigDecimal("300"), RecipeUnit.G),
				new SlotIngredient(1L, "돼지고기", new BigDecimal("100"), RecipeUnit.G)), FRIDGE, 3)).isTrue();
		// 3인분 돼지고기볶음에 돼지고기 200G·달걀 2개: 어느 쪽도 3인분이 안 됨
		assertThat(MealPlanMainPortion.meets(List.of(
				new SlotIngredient(1L, "돼지고기", new BigDecimal("200"), RecipeUnit.G),
				new SlotIngredient(2L, "달걀", new BigDecimal("2"), RecipeUnit.EA),
				new SlotIngredient(5L, "양파", new BigDecimal("1"), RecipeUnit.EA)), FRIDGE, 3)).isFalse();
		// 단위를 바꿔 비교한다(0.3KG = 300G)
		assertThat(MealPlanMainPortion.meets(List.of(
				new SlotIngredient(1L, "돼지고기", new BigDecimal("0.3"), RecipeUnit.KG)), FRIDGE, 3)).isTrue();
	}

	@Test
	void 주재료가_될_수_있는_냉장고_재료를_쓰지_않은_칸은_어긴_것이다() {
		// 채소만 쓴 칸(12-04 E2: "양파볶음"처럼 주재료 없이 일수를 채움)
		assertThat(MealPlanMainPortion.meets(List.of(
				new SlotIngredient(5L, "양파", new BigDecimal("1"), RecipeUnit.EA)), FRIDGE, 4)).isFalse();
		// 사야 할 고기(냉장고 재료 아님)와 양 없는 줄만 있으면 냉장고 주재료가 없는 것이다
		assertThat(MealPlanMainPortion.meets(List.of(
				new SlotIngredient(null, "소고기", new BigDecimal("100"), RecipeUnit.G),
				new SlotIngredient(1L, "돼지고기", null, RecipeUnit.TO_TASTE)), FRIDGE, 4)).isFalse();
	}

	@Test
	void 주재료가_될_수_있지만_단위를_바꿀_수_없으면_양은_판단하지_않고_지킨_것으로_본다() {
		FridgeStock porkPack = stock(7L, "돼지고기", "2", IngredientUnit.PACK, IngredientCategoryCode.MEAT);
		FridgeStock fishCake = stock(8L, "어묵", "300", IngredientUnit.G, IngredientCategoryCode.PROCESSED);
		Map<Long, FridgeStock> fridge = Map.of(5L, ONION, 7L, porkPack, 8L, fishCake);

		assertThat(MealPlanMainPortion.meets(List.of(
				new SlotIngredient(7L, "돼지고기", BigDecimal.ONE, RecipeUnit.PACK),
				new SlotIngredient(5L, "양파", BigDecimal.ONE, RecipeUnit.EA)), fridge, 3)).isTrue();
		assertThat(MealPlanMainPortion.meets(List.of(
				new SlotIngredient(8L, "어묵", BigDecimal.valueOf(100), RecipeUnit.G)), fridge, 3)).isTrue();
	}

	@Test
	void 다른_주재료를_적게_곁들여도_양을_판단할_수_없는_주재료가_있으면_지킨_것이다() {
		// PR #580 리뷰: 3인분 돼지고기 1팩 + 김치 100G(3인분 300G 미달)를 김치 때문에 못 만든 칸으로 보지 않는다
		FridgeStock porkPack = stock(7L, "돼지고기", "2", IngredientUnit.PACK, IngredientCategoryCode.MEAT);
		Map<Long, FridgeStock> fridge = Map.of(4L, KIMCHI, 5L, ONION, 7L, porkPack);

		assertThat(MealPlanMainPortion.meets(List.of(
				new SlotIngredient(7L, "돼지고기", BigDecimal.ONE, RecipeUnit.PACK),
				new SlotIngredient(4L, "김치", BigDecimal.valueOf(100), RecipeUnit.G),
				new SlotIngredient(5L, "양파", BigDecimal.ONE, RecipeUnit.EA)), fridge, 3)).isTrue();
		// 양을 판단할 수 있는 주재료만 있고 모두 미달이면 어긴 것이다
		assertThat(MealPlanMainPortion.meets(List.of(
				new SlotIngredient(4L, "김치", BigDecimal.valueOf(100), RecipeUnit.G),
				new SlotIngredient(5L, "양파", BigDecimal.ONE, RecipeUnit.EA)), fridge, 3)).isFalse();
	}

	@Test
	void 유제품과_단백질이_아닌_가공품은_주재료가_아니고_단백질_가공품과_계란은_주재료다() {
		// PR #580 리뷰: 냉동야채·즉석밥·우유·치즈를 주재료로 보면 채소만 쓴 끼니가 통과한다
		assertThat(MealPlanMainPortion.isMainKind(
				stock(10L, "냉동야채", "2", IngredientUnit.PACK, IngredientCategoryCode.PROCESSED))).isFalse();
		assertThat(MealPlanMainPortion.isMainKind(
				stock(11L, "즉석밥", "3", IngredientUnit.EA, IngredientCategoryCode.PROCESSED))).isFalse();
		assertThat(MealPlanMainPortion.isMainKind(
				stock(12L, "우유", "1", IngredientUnit.PACK, IngredientCategoryCode.DAIRY_EGG))).isFalse();
		assertThat(MealPlanMainPortion.isMainKind(
				stock(13L, "치즈", "1", IngredientUnit.PACK, IngredientCategoryCode.DAIRY_EGG))).isFalse();

		assertThat(MealPlanMainPortion.isMainKind(
				stock(14L, "통조림햄", "1", IngredientUnit.EA, IngredientCategoryCode.PROCESSED))).isTrue();
		assertThat(MealPlanMainPortion.isMainKind(
				stock(15L, "냉동만두", "1", IngredientUnit.PACK, IngredientCategoryCode.PROCESSED))).isTrue();
		assertThat(MealPlanMainPortion.isMainKind(
				stock(16L, "소시지", "1", IngredientUnit.PACK, IngredientCategoryCode.MEAT))).isTrue();
		assertThat(MealPlanMainPortion.isMainKind(
				stock(17L, "참치캔", "2", IngredientUnit.EA, IngredientCategoryCode.SEAFOOD))).isTrue();
		assertThat(MealPlanMainPortion.isMainKind(EGG)).isTrue();
		assertThat(MealPlanMainPortion.isMainKind(
				stock(18L, "메추리알", "10", IngredientUnit.EA, IngredientCategoryCode.DAIRY_EGG))).isTrue();

		FridgeStock frozenVeg = stock(10L, "냉동야채", "2", IngredientUnit.PACK, IngredientCategoryCode.PROCESSED);
		assertThat(MealPlanMainPortion.meets(List.of(
				new SlotIngredient(10L, "냉동야채", BigDecimal.ONE, RecipeUnit.PACK),
				new SlotIngredient(5L, "양파", BigDecimal.ONE, RecipeUnit.EA)), Map.of(5L, ONION, 10L, frozenVeg), 3))
				.isFalse();
	}
}
