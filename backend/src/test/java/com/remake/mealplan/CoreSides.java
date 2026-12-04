package com.remake.mealplan;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.mealplan.domain.SlotIngredient;
import com.remake.recipe.domain.RecipeUnit;

/**
 * 테스트 AI 가짜 칸에 붙이는 사야 할 곁재료 2개(#556, 끼니마다 재료 3가지 이상 MealPlanCoreIngredients).
 * 테스트 냉장고 재료와 이름이 겹치지 않게 골랐다. 양이 있어 장바구니에 담긴다(칸마다 2줄).
 */
final class CoreSides {

	static final SlotIngredient SHIITAKE = new SlotIngredient(null, "표고버섯", BigDecimal.valueOf(2), RecipeUnit.EA,
			IngredientCategoryCode.VEGETABLE);
	static final SlotIngredient BOK_CHOY = new SlotIngredient(null, "청경채", BigDecimal.ONE, RecipeUnit.EA,
			IngredientCategoryCode.VEGETABLE);
	/** 칸마다 장바구니에 더 담기는 줄 수. */
	static final int CART_LINES = 2;
	/**
	 * 테스트 헬퍼 fridgeGrams가 만드는 냉장고 재료의 카테고리. 주재료가 없는 칸(채소만 쓴 칸)은 못 만든 칸이라(#556 E2,
	 * MealPlanMainPortion.meets) 주재료가 될 수 있는 두부·콩으로 둔다. 이름에 "두부"가 없으면 주재료 양을 판단하지 않으므로
	 * 테스트가 칸마다 정한 양(100g 등)이 그대로 통과한다. 이름("대파" 등)은 원래 테스트 그대로 둔다. 가공품은 단백질 이름만
	 * 주재료라(PR #580 리뷰) 쓰지 않는다.
	 */
	static final String MAIN_CATEGORY = "BEAN_TOFU";

	private CoreSides() {
	}

	/** 주어진 재료 뒤에 곁재료 2개를 붙인다. */
	static List<SlotIngredient> with(SlotIngredient... ingredients) {
		List<SlotIngredient> result = new ArrayList<>(Arrays.asList(ingredients));
		result.add(SHIITAKE);
		result.add(BOK_CHOY);
		return result;
	}
}
