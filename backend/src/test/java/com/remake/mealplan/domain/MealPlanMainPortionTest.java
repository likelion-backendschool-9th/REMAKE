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
	void 최소량을_정할_수_있는_재료를_쓰지_않았거나_냉장고에_없는_재료면_판단하지_않는다() {
		// 채소 주재료
		assertThat(MealPlanMainPortion.meets(List.of(
				new SlotIngredient(5L, "양파", new BigDecimal("1"), RecipeUnit.EA)), FRIDGE, 4)).isTrue();
		// 사야 할 고기(냉장고 재료 아님)와 양 없는 줄
		assertThat(MealPlanMainPortion.meets(List.of(
				new SlotIngredient(null, "소고기", new BigDecimal("100"), RecipeUnit.G),
				new SlotIngredient(1L, "돼지고기", null, RecipeUnit.TO_TASTE)), FRIDGE, 4)).isTrue();
	}
}
