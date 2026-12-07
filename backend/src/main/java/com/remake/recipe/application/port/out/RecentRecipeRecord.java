package com.remake.recipe.application.port.out;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 최근 생성한 미저장 레시피 목록 한 줄을 만드는 데 필요한 값.
 *
 * @param ingredientNames 재료 이름. 레시피 재료 순서
 */
public record RecentRecipeRecord(Long recipeId, String title, List<String> ingredientNames, LocalDateTime createdAt) {

	public RecentRecipeRecord {
		ingredientNames = List.copyOf(ingredientNames);
	}
}
