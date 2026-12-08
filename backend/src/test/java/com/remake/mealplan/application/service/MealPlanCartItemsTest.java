package com.remake.mealplan.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.function.UnaryOperator;

import org.junit.jupiter.api.Test;

import com.remake.cart.application.port.in.CartAdditionCommand;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.mealplan.application.port.out.GeneratedMealSlot;
import com.remake.mealplan.domain.MealType;
import com.remake.mealplan.domain.SlotIngredient;
import com.remake.recipe.domain.RecipeUnit;

class MealPlanCartItemsTest {

	private static final LocalDate DAY = LocalDate.of(2026, 12, 10);

	private static GeneratedMealSlot slot(SlotIngredient... ingredients) {
		return new GeneratedMealSlot(DAY, MealType.DINNER, "대파볶음", 10, null, List.of(ingredients),
				List.of("대파를 썬다", "볶는다", "간한다"));
	}

	private static SlotIngredient bought(String name, String amount, RecipeUnit unit,
			IngredientCategoryCode category) {
		return new SlotIngredient(null, name, amount == null ? null : new BigDecimal(amount), unit, category);
	}

	@Test
	void 냉장고와_연결되지_않은_재료는_같은_이름의_냉장고_재료가_있어도_담는다() {
		// 냉장고에 같은 이름(대파 g)이 있어도, 그 냉장고 단위로 양을 계산할 수 없어 연결하지 않은 줄(단)은 담는다(#707 E1)
		List<CartAdditionCommand> commands = MealPlanCartItems.shortages(
				slot(bought("대파", "1", RecipeUnit.BUNCH, IngredientCategoryCode.VEGETABLE)), 7L, 8L, UnaryOperator.identity());

		assertThat(commands).containsExactly(new CartAdditionCommand(7L, 8L, "대파", BigDecimal.ONE, RecipeUnit.BUNCH,
				IngredientCategoryCode.VEGETABLE));
	}

	@Test
	void 냉장고_재료_줄_양_없는_재료_물_카테고리_없는_재료_긴_이름은_담지_않는다() {
		SlotIngredient fromFridge = new SlotIngredient(1L, "양파", BigDecimal.ONE, RecipeUnit.EA,
				IngredientCategoryCode.VEGETABLE);
		String longName = "가".repeat(MealPlanCartItems.CART_NAME_MAX_LENGTH + 1);

		List<CartAdditionCommand> commands = MealPlanCartItems.shortages(slot(fromFridge,
				bought("소금", null, RecipeUnit.PINCH, IngredientCategoryCode.SEASONING),
				bought("물", "200", RecipeUnit.ML, IngredientCategoryCode.BEVERAGE),
				bought("이름모를재료", "1", RecipeUnit.EA, null),
				bought(longName, "1", RecipeUnit.EA, IngredientCategoryCode.ETC),
				bought("두부", "0.5", RecipeUnit.EA, IngredientCategoryCode.BEAN_TOFU)), 7L, 8L, UnaryOperator.identity());

		assertThat(commands).extracting(CartAdditionCommand::ingredientName).containsExactly("두부");
	}

	@Test
	void 담기_전에_넘겨받은_변환을_줄마다_적용한다() {
		List<CartAdditionCommand> commands = MealPlanCartItems.shortages(
				slot(bought("된장", "1", RecipeUnit.TBSP, IngredientCategoryCode.SEASONING)), 7L, 8L,
				line -> new SlotIngredient(null, line.name(), new BigDecimal("17.25"), RecipeUnit.G, line.categoryCode()));

		assertThat(commands).containsExactly(new CartAdditionCommand(7L, 8L, "된장", new BigDecimal("17.25"), RecipeUnit.G,
				IngredientCategoryCode.SEASONING));
	}
}
