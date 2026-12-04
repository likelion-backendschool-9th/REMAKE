package com.remake.share.application.service;

import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.remake.share.application.port.in.ExpireHiddenSharedRecipesUseCase;
import com.remake.share.application.port.out.ExpireHiddenSharedRecipePort;
import com.remake.share.application.port.out.ManageSharedRecipePort;
import com.remake.share.application.port.out.SharedRecipePhotoDeletionPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
class HiddenSharedRecipeExpiryService implements ExpireHiddenSharedRecipesUseCase {
	private final HiddenSharedRecipePolicy policy;
	private final ManageSharedRecipePort management;
	private final ExpireHiddenSharedRecipePort posts;
	private final SharedRecipePhotoDeletionPort pending;
	private final SharedRecipePhotoDeletionService cleanup;
	private final Clock clock;

	@Override
	@Transactional
	public int expire() {
		if (!policy.restrictionsActive()) { return 0; }
		// 운영자 처리·작성자 삭제·주간 확정과 동일한 잠금 순서를 유지한다.
		management.lockDeletionAndSettlement();
		LocalDateTime now = LocalDateTime.now(clock);
		var expired = posts.lockExpired(now.minusDays(30));
		for (var post : expired) {
			pending.enqueue(post.imageKey());
			posts.purge(post.id(), now);
		}
		if (!expired.isEmpty()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					for (var post : expired) {
						try { cleanup.deleteAfterCommit(post.imageKey()); }
						catch (RuntimeException failure) { log.warn("숨김 공유 사진 정리 대기 유지: {}", post.imageKey()); }
					}
				}
			});
		}
		return expired.size();
	}
}
