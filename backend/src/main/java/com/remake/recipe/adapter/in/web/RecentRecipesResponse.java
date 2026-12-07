package com.remake.recipe.adapter.in.web;

import java.time.LocalDateTime;
import java.util.List;

import com.remake.recipe.application.port.in.GetRecentRecipesUseCase.RecentRecipeItem;
import com.remake.recipe.application.port.in.GetRecentRecipesUseCase.RecentRecipes;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 최근 생성한 미저장 레시피(3일 임시 보관) 목록 응답.
 * 저장하지 않고 나온 빠른·커스텀 생성 레시피를 최근 3일 이내 최신순으로 돌려준다.
 */
public record RecentRecipesResponse(int retentionDays, List<Item> items) {

	@Schema(name = "RecentRecipeItem")
	public record Item(Long recipeId, String title, String ingredientSummary, int extraIngredientCount,
			LocalDateTime createdAt, LocalDateTime expiresAt) {

		static Item from(RecentRecipeItem item) {
			return new Item(item.recipeId(), item.title(), item.ingredientSummary(), item.extraIngredientCount(),
					item.createdAt(), item.expiresAt());
		}
	}

	static RecentRecipesResponse from(RecentRecipes result) {
		return new RecentRecipesResponse(result.retentionDays(),
				result.items().stream().map(Item::from).toList());
	}
}
