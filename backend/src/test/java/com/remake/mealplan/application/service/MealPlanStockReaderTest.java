package com.remake.mealplan.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.mealplan.application.port.out.GeneratedMealSlot;
import com.remake.mealplan.domain.FridgeStock;
import com.remake.mealplan.domain.MealType;
import com.remake.mealplan.domain.SlotIngredient;
import com.remake.recipe.domain.RecipeUnit;

// 이름으로 냉장고 재료 다시 연결하기(#91)의 단위 기준: Spring 없이 확인한다.
class MealPlanStockReaderTest {

	private static final LocalDate DAY = LocalDate.of(2026, 12, 8);
	private static final long GARLIC = 7L;

	private static GeneratedMealSlot slotUsing(SlotIngredient ingredient) {
		return new GeneratedMealSlot(DAY, MealType.DINNER, "마늘 볶음", 10, null, List.of(ingredient), List.of("볶는다."));
	}

	private static FridgeStock garlic() {
		return new FridgeStock(GARLIC, "다진마늘", new BigDecimal("200"), IngredientUnit.G, DAY.plusDays(5),
				IngredientCategoryCode.VEGETABLE);
	}

	@Test
	void g_ml이_있으면_큰술로_쓴_줄도_g인_냉장고_재료로_다시_연결한다() {
		// #610: AI가 냉장고 id 없이 "다진마늘 1큰술"을 쓰면, 냉장고 다진마늘(g)에 g/ml이 있을 때만 연결한다
		SlotIngredient written = new SlotIngredient(null, "다진마늘", BigDecimal.ONE, RecipeUnit.TBSP);

		GeneratedMealSlot linked = MealPlanStockReader.relinkFridgeByName(slotUsing(written),
				List.of(garlic().withGramsPerMl(new BigDecimal("0.8"))));
		GeneratedMealSlot notLinked = MealPlanStockReader.relinkFridgeByName(slotUsing(written), List.of(garlic()));

		assertThat(linked.ingredients()).singleElement()
				.satisfies(ingredient -> assertThat(ingredient.fridgeIngredientId()).isEqualTo(GARLIC));
		assertThat(notLinked.ingredients()).singleElement()
				.satisfies(ingredient -> assertThat(ingredient.usesFridge()).isFalse());
	}
}
