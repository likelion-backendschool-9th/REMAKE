package com.remake.recipe.application.port.in;

import java.util.Collection;
import java.util.Map;

import org.springframework.data.domain.Page;

import com.remake.recipe.domain.SavedRecipeFilter;
import com.remake.recipe.domain.SavedRecipeSort;

/** 저장 목록(API 33). 저장이 0개이거나 필터 결과가 없으면 빈 목록이다. */
public interface GetSavedRecipesUseCase {

	/**
	 * @param totalCount 필터와 상관없는 전체 저장 수("저장한 레시피 N")
	 * @param items      필터·정렬을 적용한 한 쪽
	 */
	record SavedRecipes(long totalCount, Page<RecipeListItem> items) {
	}

	SavedRecipes getSavedRecipes(Long userId, SavedRecipeFilter filter, SavedRecipeSort sort, int page, int size);

	/**
	 * 레시피마다 즐겨찾기 여부. 내 저장 목록에 있는 레시피만 들어 있고, 저장하지 않은 레시피는 결과에 없다.
	 * 레시피 탭 "공유한 글" 보기가 공유 글의 원본 레시피 별을 그릴 때 쓴다.
	 */
	Map<Long, Boolean> getFavorites(Long userId, Collection<Long> recipeIds);
}
