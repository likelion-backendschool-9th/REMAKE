package com.remake.share.application.port.in;

import java.time.LocalDateTime;

import com.remake.global.common.PageResponse;
import com.remake.share.domain.MySharedRecipeSort;
import com.remake.share.domain.SharedRecipe;
import io.swagger.v3.oas.annotations.media.Schema;

public interface GetMySharedRecipesUseCase {
	PageResponse<Item> getMine(Long userId, MySharedRecipeSort sort, int page, int size);

	default PageResponse<Item> getMine(Long userId, int page, int size) {
		return getMine(userId, MySharedRecipeSort.SHARED_DESC, page, size);
	}

	/**
	 * @param recipeId 공유한 원본 레시피(내가 만든 레시피). 즐겨찾기 켜고 끄기(API 36·37)에 쓴다
	 * @param ingredientSummary 원본 레시피 재료 앞 3개 이름을 " · "로 이은 요약(저장 목록·랭킹과 같은 규칙).
	 *                          숨김 정책이 title을 가린 HIDDEN 글은 null
	 * @param extraIngredientCount 요약에 보이지 않은 나머지 재료 수(0 이상). ingredientSummary가 null이면 null
	 * @param favorite 원본 레시피의 즐겨찾기 여부. 원본을 내 저장 목록에 두지 않았으면 null(즐겨찾기를 걸 수 없음)
	 */
	@Schema(name = "MySharedRecipeItem")
	record Item(Long id, Long recipeId, @Schema(nullable = true) String title, @Schema(nullable = true) String imageUrl,
			@Schema(nullable = true) String ingredientSummary, @Schema(nullable = true) Integer extraIngredientCount,
			SharedRecipe.Status status, LocalDateTime sharedAt, boolean canDelete, boolean canEdit,
			@Schema(nullable = true) LocalDateTime editedAt, @Schema(nullable = true) Boolean favorite) { }
}
