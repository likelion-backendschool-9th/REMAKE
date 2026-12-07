package com.remake.mealplan.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.remake.recipe.domain.RecipeUnit;

// 목적별 재료 양(12-07 식단표 정밀 분석 D7): 가벼운 식단은 밥 1인분 쌀 50g(약 0.3컵)
class MealPlanPurposeAmountsTest {

	private static SlotIngredient line(Long fridgeId, String name, String amount, RecipeUnit unit) {
		return new SlotIngredient(fridgeId, name, new BigDecimal(amount), unit);
	}

	@Test
	void 가벼운_식단은_1인분_50g보다_많은_쌀을_g으로_줄이고_냉장고_연결은_그대로_둔다() {
		// 2인분: 쌀 160g → 100g, 0.2kg → 100g, 컵으로 쓴 현미 1컵(1인분 0.3컵 초과)도 → 100g. 냉장고 쌀(id 7) 연결은 그대로
		List<SlotIngredient> limited = MealPlanPurposeAmounts.limit(MealPurpose.DIET, 2, List.of(
				line(7L, "쌀", "160", RecipeUnit.G),
				line(null, "쌀", "0.2", RecipeUnit.KG),
				line(null, "현미", "1", RecipeUnit.CUP),
				line(null, "양파", "200", RecipeUnit.G)));

		assertThat(limited.get(0).amount()).isEqualByComparingTo("100");
		assertThat(limited.get(0).unit()).isEqualTo(RecipeUnit.G);
		assertThat(limited.get(0).fridgeIngredientId()).isEqualTo(7L);
		assertThat(limited.get(1).amount()).isEqualByComparingTo("100");
		assertThat(limited.get(1).unit()).isEqualTo(RecipeUnit.G);
		assertThat(limited.get(2).amount()).isEqualByComparingTo("100");
		assertThat(limited.get(2).unit()).isEqualTo(RecipeUnit.G);
		assertThat(limited.get(3).amount()).isEqualByComparingTo("200");
	}

	@Test
	void 적은_쌀과_개수로_쓴_쌀과_다른_목적은_그대로_둔다() {
		List<SlotIngredient> ingredients = List.of(line(null, "쌀", "100", RecipeUnit.G),
				line(null, "쌀", "0.3", RecipeUnit.CUP), line(null, "쌀", "2", RecipeUnit.EA));

		assertThat(MealPlanPurposeAmounts.limit(MealPurpose.DIET, 2, ingredients)).isEqualTo(ingredients);
		List<SlotIngredient> balanced = List.of(line(null, "쌀", "160", RecipeUnit.G));
		for (MealPurpose purpose : List.of(MealPurpose.BALANCED, MealPurpose.HIGH_PROTEIN, MealPurpose.SIMPLE,
				MealPurpose.SAVING)) {
			assertThat(MealPlanPurposeAmounts.limit(purpose, 2, balanced)).isEqualTo(balanced);
		}
	}
}
