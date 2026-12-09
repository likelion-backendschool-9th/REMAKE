package com.remake.mealplan.domain;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;

/**
 * 살 재료(냉장고에 없거나 모자란 재료)를 장바구니에 담을 단위(#707 E2). 재료 사전 단위를 쓴다(냉장고에 넣을 때와 같은 단위).
 * application 쪽에서 재료 영역의 단위 결정(ResolveIngredientUnitUseCase)으로 채워 고르기에 넘긴다.
 */
@FunctionalInterface
public interface MealPlanPurchaseUnits {

	/** 이름·카테고리로 정한 단위. 사전에 없으면 재료 영역 규칙대로 EA다. */
	IngredientUnit unitOf(String name, IngredientCategoryCode categoryCode);
}
