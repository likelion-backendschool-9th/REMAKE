package com.remake.recipe.adapter.in.web;

import java.time.LocalDateTime;

import com.remake.recipe.application.port.in.GetSavedRecipesUseCase.SavedRecipeItem;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 저장 목록 한 줄(API 33). ingredientSummary는 앞 3개 재료를 " · "로 이은 것, extraIngredientCount는 나머지 개수("+N").
 * saved가 false면 3일 임시 보관 중인 미저장 레시피이며 expiresAt이 목록 만료 시각이다(#681).
 */
public record SavedRecipeItemResponse(Long recipeId, String title, String ingredientSummary,
		int extraIngredientCount, boolean favorite, boolean saved,
		@Schema(nullable = true) LocalDateTime expiresAt) {

	static SavedRecipeItemResponse from(SavedRecipeItem item) {
		return new SavedRecipeItemResponse(item.recipeId(), item.title(), item.ingredientSummary(),
				item.extraIngredientCount(), item.favorite(), item.saved(), item.expiresAt());
	}
}
