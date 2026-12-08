package com.remake.ingredient.application.port.in;

import com.remake.ingredient.domain.IngredientDetail;

/** 재료 상세 조회. 카테고리와 오늘 기준 D-day·상태를 붙여 돌려준다. */
public interface GetIngredientUseCase {

	/** 사용자 본인의 재료. 없거나 다른 사용자의 재료면 BusinessException(INGREDIENT_NOT_FOUND) */
	IngredientDetail getIngredient(Long userId, Long ingredientId);

	/**
	 * 재료 상세(API 13, #614). 같은 재료·같은 소비기한으로 묶인 원본이 있으면 묶음 전체를 한 건으로 돌려준다
	 * (가장 먼저 등록된 원본의 값, 양은 합, ingredientIds는 원본 id). 원본이 하나면 getIngredient와 같다.
	 */
	IngredientDetail getIngredientGroup(Long userId, Long ingredientId);
}
