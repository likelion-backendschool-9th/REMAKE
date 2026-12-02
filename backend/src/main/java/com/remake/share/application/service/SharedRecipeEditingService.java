package com.remake.share.application.service;

import java.time.Clock;
import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.share.application.port.in.CheckUserSanctionUseCase;
import com.remake.share.application.port.in.SharedRecipePhotoUpload;
import com.remake.share.application.port.in.StoreSharedRecipePhotoUseCase;
import com.remake.share.application.port.in.UpdateSharedRecipeUseCase;
import com.remake.share.application.port.out.ManageSharedRecipePort;
import com.remake.share.application.port.out.SharedRecipePhotoDeletionPort;
import com.remake.share.domain.SharedRecipe;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
class SharedRecipeEditingService implements UpdateSharedRecipeUseCase {
	private final ManageSharedRecipePort posts;
	private final StoreSharedRecipePhotoUseCase photos;
	private final SharedRecipePhotoDeletionPort pending;
	private final SharedRecipePhotoDeletionService cleanup;
	private final CheckUserSanctionUseCase sanctions;
	private final HiddenSharedRecipePolicy hiddenPolicy;
	private final Clock clock;

	@Override
	@Transactional
	public Result update(Long userId, Long id, String title, SharedRecipePhotoUpload photo) {
		if (userId == null || userId <= 0 || id == null || id <= 0 || title == null || title.isBlank()
				|| title.length() > SharedRecipe.TITLE_MAX_LENGTH || title.indexOf('\0') >= 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		// 운영자 숨김·삭제·저장과 같은 글 행을 잠그고, 최신 상태에서 권한을 확인한다.
		SharedRecipe post = posts.lockOwned(userId, id)
				.orElseThrow(() -> new BusinessException(ErrorCode.SHARED_RECIPE_NOT_FOUND));
		if (hiddenPolicy.restricts(post)) {
			throw hiddenPolicy.denied();
		}
		if (post.status() != SharedRecipe.Status.VISIBLE) {
			throw new BusinessException(ErrorCode.SHARED_RECIPE_NOT_FOUND);
		}
		if (sanctions.isAccountSuspended(userId)) {
			throw new BusinessException(ErrorCode.ACCOUNT_SUSPENDED);
		}
		if (sanctions.isShareSuspended(userId)) {
			throw new BusinessException(ErrorCode.SHARE_SUSPENDED);
		}
		String normalized = title.strip();
		if (photo == null && normalized.equals(post.title())) {
			return new Result(id, post.title(), SharedRecipe.imageUrl(id, post.imageKey(), post.editedAt()),
					post.createdAt(), post.editedAt());
		}
		String key = photo == null ? post.imageKey() : photos.store(photo);
		LocalDateTime now = LocalDateTime.now(clock);
		posts.updateContent(id, normalized, key, now);
		if (photo != null) {
			String oldKey = post.imageKey();
			pending.enqueue(oldKey);
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					try {
						cleanup.deleteAfterCommit(oldKey);
					} catch (RuntimeException failure) {
						log.warn("교체된 공유 사진 정리 대기 유지: {}", oldKey);
					}
				}
			});
		}
		return new Result(id, normalized, SharedRecipe.imageUrl(id, key, now), post.createdAt(), now);
	}
}
