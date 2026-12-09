package com.remake.mealplan.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.recipe.domain.RecipeUnit;

class MealPlanSeasoningDensityTest {

	private static final LocalDate DAY = LocalDate.of(2026, 12, 9);
	private static final MealPlanIngredientNames NAMES = new MealPlanIngredientNames(new MealPlanCombinationRules(
			Map.of("소금", IngredientCategoryCode.SEASONING, "설탕", IngredientCategoryCode.SEASONING, "후추",
					IngredientCategoryCode.SEASONING, "깨", IngredientCategoryCode.SEASONING),
			Map.of(), Map.of(), Map.of(), Set.of()));
	private static final MealPlanSeasoningDensity DENSITY = new MealPlanSeasoningDensity(NAMES);

	private static FridgeStock seasoning(String name, String grams) {
		return new FridgeStock(1L, name, new BigDecimal(grams), IngredientUnit.G, DAY.plusDays(300),
				IngredientCategoryCode.SEASONING);
	}

	@Test
	void 기본_양념_이름과_다른_표기에_근사값을_채운다() {
		assertThat(DENSITY.withFallback(seasoning("소금", "500")).gramsPerMl()).isEqualByComparingTo("1.0");
		assertThat(DENSITY.withFallback(seasoning("꽃소금", "500")).gramsPerMl()).isEqualByComparingTo("1.0");
		assertThat(DENSITY.withFallback(seasoning("흑설탕", "500")).gramsPerMl()).isEqualByComparingTo("0.85");
		assertThat(DENSITY.withFallback(seasoning("고추장", "500")).gramsPerMl()).isEqualByComparingTo("1.25");
		assertThat(DENSITY.withFallback(seasoning("된장", "500")).gramsPerMl()).isEqualByComparingTo("1.15");
		assertThat(DENSITY.withFallback(seasoning("후춧가루", "50")).gramsPerMl()).isEqualByComparingTo("0.45");
		assertThat(DENSITY.withFallback(seasoning("참깨", "100")).gramsPerMl()).isEqualByComparingTo("0.6");
	}

	@Test
	void 환산표_값이_있거나_양념이_아니거나_맞는_이름이_없으면_그대로_둔다() {
		FridgeStock withTable = seasoning("소금", "500").withGramsPerMl(new BigDecimal("1.3"));
		assertThat(DENSITY.withFallback(withTable).gramsPerMl()).isEqualByComparingTo("1.3");
		FridgeStock vegetable = new FridgeStock(2L, "소금", new BigDecimal("1"), IngredientUnit.G, DAY,
				IngredientCategoryCode.VEGETABLE);
		assertThat(DENSITY.withFallback(vegetable).gramsPerMl()).isNull();
		// 들깨가루는 깨(참깨)가 아니다. 굴소스는 표에 없다
		assertThat(DENSITY.withFallback(seasoning("들깨가루", "100")).gramsPerMl()).isNull();
		assertThat(DENSITY.withFallback(seasoning("굴소스", "300")).gramsPerMl()).isNull();
	}

	@Test
	void 근사값이_있으면_AI_작은술_소금이_냉장고_g_소금에_붙고_장부에서_빠진다() {
		StockLedger ledger = StockLedger.of(List.of(DENSITY.withFallback(seasoning("소금", "500"))), List.of(), DAY);
		MealPlanSeasonings seasonings = new MealPlanSeasonings(NAMES);

		MealPlanSeasonings.Applied applied = seasonings.apply(DAY, List.of(),
				List.of(new SlotIngredient(null, "소금", new BigDecimal("0.5"), RecipeUnit.TSP)), ledger,
				AllergenIngredients.of(List.of()));

		// 0.5작은술 = 2.5ml × 1.0 = 2.5g
		assertThat(applied.ingredients().getFirst().fridgeIngredientId()).isEqualTo(1L);
		assertThat(applied.ledger().available().getFirst().amount()).isEqualByComparingTo("497.5");
	}
}
