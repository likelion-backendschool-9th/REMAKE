package com.remake.share.application.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.remake.global.common.PageResponse;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.recipe.application.port.in.GetSavedRecipesUseCase;
import com.remake.share.application.port.in.CheckUserSanctionUseCase;
import com.remake.share.application.port.in.DeleteSharedRecipeUseCase;
import com.remake.share.application.port.in.GetMySharedRecipesUseCase;
import com.remake.share.application.port.out.ManageSharedRecipePort;
import com.remake.share.application.port.out.SharedRecipePhotoDeletionPort;
import com.remake.share.domain.MySharedRecipeSort;
import com.remake.share.domain.SharedRecipe;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
class SharedRecipeManagementService implements DeleteSharedRecipeUseCase, GetMySharedRecipesUseCase {
	private final ManageSharedRecipePort posts;
	private final SharedRecipePhotoDeletionPort pending;
	private final SharedRecipePhotoDeletionService cleanup;
	private final Clock clock;
	private final HiddenSharedRecipePolicy hiddenPolicy;
	private final CheckUserSanctionUseCase sanctions;
	private final GetSavedRecipesUseCase savedRecipes;

	@Override
	@Transactional(readOnly = true)
	public PageResponse<Item> getMine(Long userId, MySharedRecipeSort sort, int page, int size) {
		if (userId == null || userId <= 0 || sort == null || page < 0 || size < 1 || size > 100) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		boolean editable = !sanctions.isAccountSuspended(userId) && !sanctions.isShareSuspended(userId);
		var mine = posts.loadMine(userId, sort, page, size);
		// 공유 글 줄에도 원본 레시피의 즐겨찾기 별을 보인다. 원본을 저장 목록에 두지 않았으면 결과에 없어 null이다
		Map<Long, Boolean> favorites = savedRecipes.getFavorites(userId,
				mine.getContent().stream().map(SharedRecipe::recipeId).distinct().toList());
		return PageResponse.from(mine, post -> {
			boolean visible = post.status() == SharedRecipe.Status.VISIBLE;
			boolean restricted = hiddenPolicy.restricts(post);
			return new Item(post.id(), post.recipeId(), restricted ? null : post.title(),
					visible ? SharedRecipe.imageUrl(post.id(), post.imageKey(), post.editedAt()) : null,
					post.status(), post.createdAt(), !restricted, visible && editable, post.editedAt(),
					favorites.get(post.recipeId()));
		});
	}

	@Override
	@Transactional
	public void delete(Long userId, Long id) {
		if (userId == null || userId <= 0 || id == null || id <= 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		posts.lockDeletionAndSettlement();
		SharedRecipe post = posts.lockOwned(userId, id)
				.orElseThrow(() -> new BusinessException(ErrorCode.SHARED_RECIPE_NOT_FOUND));
		if (post.status() == SharedRecipe.Status.DELETED) {
			return;
		}
		if (hiddenPolicy.restricts(post)) {
			throw hiddenPolicy.denied();
		}
		String key = post.imageKey();
		pending.enqueue(key);
		posts.markDeleted(id, LocalDateTime.now(clock));
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				try {
					cleanup.deleteAfterCommit(key);
				} catch (RuntimeException failure) {
					log.warn("공유 사진 정리 대기 유지: {}", key);
				}
			}
		});
	}
}
