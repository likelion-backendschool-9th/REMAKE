package com.remake.mealplan.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;

class MealPlanSidePortionTest {

	private static FridgeStock stock(String name, String amount, IngredientUnit unit, IngredientCategoryCode category) {
		return new FridgeStock(1L, name, new BigDecimal(amount), unit, LocalDate.of(2026, 12, 31), category);
	}

	@Test
	void 채소_한_끼_곁재료_양은_단위와_이름별_1인분_양에_인분을_곱한다() {
		assertThat(MealPlanSidePortion.perMeal(stock("대파", "3", IngredientUnit.BUNCH, IngredientCategoryCode.VEGETABLE), 3))
				.contains(new BigDecimal("0.3"));
		assertThat(MealPlanSidePortion.perMeal(stock("양파", "3", IngredientUnit.EA, IngredientCategoryCode.VEGETABLE), 3))
				.contains(new BigDecimal("0.9"));
		assertThat(MealPlanSidePortion.perMeal(stock("감자", "4", IngredientUnit.EA, IngredientCategoryCode.VEGETABLE), 2))
				.contains(new BigDecimal("1.0"));
		assertThat(MealPlanSidePortion.perMeal(stock("양배추", "1", IngredientUnit.EA, IngredientCategoryCode.VEGETABLE), 3))
				.contains(new BigDecimal("0.3"));
		assertThat(MealPlanSidePortion.perMeal(stock("시금치", "200", IngredientUnit.G, IngredientCategoryCode.VEGETABLE), 2))
				.contains(new BigDecimal("100"));
		assertThat(MealPlanSidePortion.mealsPossible(
				stock("양파", "3", IngredientUnit.EA, IngredientCategoryCode.VEGETABLE), 3)).contains(3);
	}

	@Test
	void 채소가_아니거나_정할_수_없는_단위면_비어_있다() {
		assertThat(MealPlanSidePortion.perMeal(stock("돼지고기", "600", IngredientUnit.G, IngredientCategoryCode.MEAT), 3))
				.isEmpty();
		assertThat(MealPlanSidePortion.perMeal(stock("간장", "500", IngredientUnit.ML, IngredientCategoryCode.SEASONING), 3))
				.isEmpty();
		assertThat(MealPlanSidePortion.perMeal(stock("콩나물", "1", IngredientUnit.L, IngredientCategoryCode.VEGETABLE), 3))
				.isEmpty();
	}
}
