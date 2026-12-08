package com.remake.share.application.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.remake.global.common.PageResponse;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.recipe.application.port.in.GetRecipeIngredientSummariesUseCase;
import com.remake.recipe.application.port.in.GetSavedRecipesUseCase;
import com.remake.recipe.domain.IngredientSummary;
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
	private final GetRecipeIngredientSummariesUseCase ingredientSummaries;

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
		Map<Long, IngredientSummary> summaries = summaries(mine.getContent());
		return PageResponse.from(mine, post -> {
			boolean visible = post.status() == SharedRecipe.Status.VISIBLE;
			boolean restricted = hiddenPolicy.restricts(post);
			IngredientSummary summary = restricted ? null : summaries.get(post.recipeId());
			return new Item(post.id(), post.recipeId(), restricted ? null : post.title(),
					visible ? SharedRecipe.imageUrl(post.id(), post.imageKey(), post.editedAt()) : null,
					summary == null ? null : summary.summary(), summary == null ? null : summary.extraCount(),
					post.status(), post.createdAt(), !restricted, visible && editable, post.editedAt(),
					favorites.get(post.recipeId()));
		});
	}

	/**
	 * 카드의 재료 요약을 페이지 단위로 한 번에 읽는다(글마다 따로 읽지 않음). 숨김 정책이 제목을 가린 글은 요약도 가리므로
	 * 그 원본 id는 넘기지 않는다. 나머지는 모두 본인이 만든 원본이라 HIDDEN이어도 본인에게 보여도 된다.
	 */
	private Map<Long, IngredientSummary> summaries(List<SharedRecipe> posts) {
		List<Long> recipeIds = posts.stream().filter(post -> !hiddenPolicy.restricts(post))
				.map(SharedRecipe::recipeId).distinct().toList();
		return recipeIds.isEmpty() ? Map.of() : ingredientSummaries.getIngredientSummaries(recipeIds);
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
