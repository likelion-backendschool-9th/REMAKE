package com.remake.recipe.application.port.in;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Map;

import org.springframework.data.domain.Page;

import com.remake.recipe.domain.SavedRecipeFilter;
import com.remake.recipe.domain.SavedRecipeSort;

/** 저장 목록(API 33). 저장한 레시피와 최근 3일 미저장 레시피(빠른·커스텀)를 돌려준다(#681·#682). */
public interface GetSavedRecipesUseCase {

	/**
	 * 저장 목록 한 줄.
	 *
	 * @param saved     저장한 레시피면 true, 3일 유예 중인 미저장 레시피면 false
	 * @param expiresAt 미저장 레시피가 목록에서 빠지는 시각(저장한 레시피는 null)
	 */
	record SavedRecipeItem(Long recipeId, String title, String ingredientSummary, int extraIngredientCount,
			boolean favorite, boolean saved, LocalDateTime expiresAt) {
	}

	/**
	 * @param totalCount 필터와 상관없는 전체 보기 개수("사용자 레시피 N": 저장한 레시피 + 3일 이내 미저장 레시피)
	 * @param items      필터·정렬을 적용한 한 쪽
	 */
	record SavedRecipes(long totalCount, Page<SavedRecipeItem> items) {
	}

	SavedRecipes getSavedRecipes(Long userId, SavedRecipeFilter filter, SavedRecipeSort sort, int page, int size);

	/**
	 * 레시피마다 즐겨찾기 여부. 내 저장 목록에 있는 레시피만 들어 있고, 저장하지 않은 레시피는 결과에 없다.
	 * 레시피 탭 "공유한 글" 보기가 공유 글의 원본 레시피 별을 그릴 때 쓴다.
	 */
	Map<Long, Boolean> getFavorites(Long userId, Collection<Long> recipeIds);
}
