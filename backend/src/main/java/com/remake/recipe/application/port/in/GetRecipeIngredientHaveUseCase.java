package com.remake.recipe.application.port.in;

import java.util.List;

import com.remake.recipe.domain.Recipe;

/**
 * 레시피 재료별 보유 여부(API 28·29·30의 ingredients[].have). 공유 레시피 상세(API 52)와 같은 규칙이다.
 * 로그인한 사용자의 냉장고에서 소비기한이 지나지 않은 재료와 이름이 정확히 같거나, 물이면 보유다.
 */
public interface GetRecipeIngredientHaveUseCase {

	/** @return recipe.ingredients()와 같은 순서·개수의 보유 여부 */
	List<Boolean> getHaveFlags(Long userId, Recipe recipe);
}
