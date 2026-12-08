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
	 * @param favorite 원본 레시피의 즐겨찾기 여부. 원본을 내 저장 목록에 두지 않았으면 null(즐겨찾기를 걸 수 없음)
	 */
	@Schema(name = "MySharedRecipeItem")
	record Item(Long id, Long recipeId, @Schema(nullable = true) String title, @Schema(nullable = true) String imageUrl,
			SharedRecipe.Status status, LocalDateTime sharedAt, boolean canDelete, boolean canEdit,
			@Schema(nullable = true) LocalDateTime editedAt, @Schema(nullable = true) Boolean favorite) { }
}
