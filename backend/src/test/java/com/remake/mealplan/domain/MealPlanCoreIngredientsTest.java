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

class MealPlanCoreIngredientsTest {

	private static final long POTATO = 1L;
	private static final long SALT = 2L;
	private static final Map<Long, FridgeStock> FRIDGE = Map.of(
			POTATO, new FridgeStock(POTATO, "감자", BigDecimal.valueOf(4), IngredientUnit.EA,
					LocalDate.of(2026, 12, 31), IngredientCategoryCode.VEGETABLE),
			SALT, new FridgeStock(SALT, "소금", BigDecimal.valueOf(500), IngredientUnit.G, LocalDate.of(2027, 12, 31),
					IngredientCategoryCode.SEASONING));

	private static SlotIngredient buy(String name, String amount, RecipeUnit unit, IngredientCategoryCode category) {
		return new SlotIngredient(null, name, amount == null ? null : new BigDecimal(amount), unit, category);
	}

	@Test
	void 양념_물_쌀_면_빵과_양_없는_재료는_세지_않는다() {
		List<SlotIngredient> potatoSoup = List.of(
				new SlotIngredient(POTATO, "감자", BigDecimal.ONE, RecipeUnit.EA),
				new SlotIngredient(SALT, "소금", BigDecimal.ONE, RecipeUnit.TSP),
				buy("물", "400", RecipeUnit.ML, null),
				buy("쌀", "1.5", RecipeUnit.CUP, IngredientCategoryCode.GRAIN),
				buy("소면", "300", RecipeUnit.G, null),
				buy("빵", "2", RecipeUnit.EA, IngredientCategoryCode.ETC),
				buy("국간장", "1", RecipeUnit.TBSP, IngredientCategoryCode.SEASONING),
				buy("대파", null, RecipeUnit.TO_TASTE, IngredientCategoryCode.VEGETABLE),
				buy("마늘", "1", RecipeUnit.PINCH, IngredientCategoryCode.VEGETABLE));

		assertThat(MealPlanCoreIngredients.count(potatoSoup, FRIDGE)).isEqualTo(1);
		assertThat(MealPlanCoreIngredients.meets(potatoSoup, FRIDGE)).isFalse();
	}

	@Test
	void 양을_정해_쓴_곁재료로_3가지를_채우면_지킨_것이다() {
		// 냉장고 감자 + 사야 할 대파 0.2단·마늘 2개(장바구니로 감)
		List<SlotIngredient> potatoSoup = List.of(
				new SlotIngredient(POTATO, "감자", BigDecimal.ONE, RecipeUnit.EA),
				buy("대파", "0.2", RecipeUnit.BUNCH, IngredientCategoryCode.VEGETABLE),
				buy("마늘", "2", RecipeUnit.EA, IngredientCategoryCode.VEGETABLE),
				buy("물", "400", RecipeUnit.ML, null));

		assertThat(MealPlanCoreIngredients.count(potatoSoup, FRIDGE)).isEqualTo(3);
		assertThat(MealPlanCoreIngredients.meets(potatoSoup, FRIDGE)).isTrue();
	}

	@Test
	void 같은_이름은_한_번만_센다() {
		List<SlotIngredient> ingredients = List.of(
				new SlotIngredient(POTATO, "감자", BigDecimal.ONE, RecipeUnit.EA),
				buy(" 감자 ", "1", RecipeUnit.EA, IngredientCategoryCode.VEGETABLE),
				buy("양파", "0.5", RecipeUnit.EA, IngredientCategoryCode.VEGETABLE));

		assertThat(MealPlanCoreIngredients.count(ingredients, FRIDGE)).isEqualTo(2);
	}

	@Test
	void 냉장고_재료는_냉장고의_카테고리로_양념을_가린다() {
		// AI는 냉장고 재료의 categoryCode를 null로 보낸다. 냉장고 소금은 SEASONING이라 세지 않는다
		List<SlotIngredient> ingredients = List.of(
				new SlotIngredient(SALT, "소금", BigDecimal.valueOf(5), RecipeUnit.G),
				new SlotIngredient(POTATO, "감자", BigDecimal.ONE, RecipeUnit.EA));

		assertThat(MealPlanCoreIngredients.count(ingredients, FRIDGE)).isEqualTo(1);
	}
}
