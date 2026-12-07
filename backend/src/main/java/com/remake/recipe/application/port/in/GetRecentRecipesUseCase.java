package com.remake.recipe.application.port.in;

import java.time.LocalDateTime;
import java.util.List;

/** 최근 생성한 미저장 레시피(3일 임시 보관) 목록 조회. */
public interface GetRecentRecipesUseCase {

	int RETENTION_DAYS = 3;

	RecentRecipes getRecentRecipes(Long userId);

	record RecentRecipes(int retentionDays, List<RecentRecipeItem> items) {

		public RecentRecipes {
			items = List.copyOf(items);
		}
	}

	record RecentRecipeItem(Long recipeId, String title, String ingredientSummary, int extraIngredientCount,
			LocalDateTime createdAt, LocalDateTime expiresAt) {
	}
}
