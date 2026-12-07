package com.remake.mealplan.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.remake.recipe.domain.RecipeUnit;

// 목적별 재료 양(12-07 식단표 정밀 분석 D7): 가벼운 식단은 밥 1인분 쌀 0.3컵
class MealPlanPurposeAmountsTest {

	private static SlotIngredient line(Long fridgeId, String name, String amount, RecipeUnit unit) {
		return new SlotIngredient(fridgeId, name, new BigDecimal(amount), unit);
	}

	@Test
	void 가벼운_식단은_1인분_0_3컵보다_많은_쌀을_줄이고_냉장고_연결은_그대로_둔다() {
		// 2인분: 쌀 1컵 → 0.6컵, 300ml(1.5컵)도 → 0.6컵. 냉장고 쌀(id 7)에 연결된 줄은 연결을 그대로 둔다
		List<SlotIngredient> limited = MealPlanPurposeAmounts.limit(MealPurpose.DIET, 2, List.of(
				line(7L, "쌀", "1", RecipeUnit.CUP),
				line(null, "현미", "300", RecipeUnit.ML),
				line(null, "양파", "1", RecipeUnit.CUP)));

		assertThat(limited.get(0).amount()).isEqualByComparingTo("0.6");
		assertThat(limited.get(0).unit()).isEqualTo(RecipeUnit.CUP);
		assertThat(limited.get(0).fridgeIngredientId()).isEqualTo(7L);
		assertThat(limited.get(1).amount()).isEqualByComparingTo("0.6");
		assertThat(limited.get(2).amount()).isEqualByComparingTo("1");
	}

	@Test
	void 적은_쌀과_무게로_쓴_쌀과_다른_목적은_그대로_둔다() {
		List<SlotIngredient> ingredients = List.of(line(null, "쌀", "0.5", RecipeUnit.CUP),
				line(null, "쌀", "300", RecipeUnit.G));

		assertThat(MealPlanPurposeAmounts.limit(MealPurpose.DIET, 2, ingredients)).isEqualTo(ingredients);
		List<SlotIngredient> balanced = List.of(line(null, "쌀", "1", RecipeUnit.CUP));
		for (MealPurpose purpose : List.of(MealPurpose.BALANCED, MealPurpose.HIGH_PROTEIN, MealPurpose.SIMPLE,
				MealPurpose.SAVING)) {
			assertThat(MealPlanPurposeAmounts.limit(purpose, 2, balanced)).isEqualTo(balanced);
		}
	}
}
