package com.remake.ingredient.application.port.in;

/** 재료 삭제. */
public interface DeleteIngredientUseCase {

	/**
	 * 사용자 본인의 재료만 지운다. 없거나 다른 사용자의 재료면 BusinessException(INGREDIENT_NOT_FOUND).
	 * 같은 재료·같은 소비기한으로 묶인 원본이 있으면(#614) 묶음의 원본을 모두 지운다(목록에서 한 줄로 보이므로).
	 */
	void deleteIngredient(Long userId, Long ingredientId);
}
