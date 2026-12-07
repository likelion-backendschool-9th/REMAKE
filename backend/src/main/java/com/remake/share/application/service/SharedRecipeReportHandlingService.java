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
import com.remake.share.application.port.in.HandleSharedRecipeReportUseCase;
import com.remake.share.application.port.out.ManageSharedRecipePort;
import com.remake.share.application.port.out.ManageSharedRecipeReportPort;
import com.remake.share.application.port.out.ManageSharedRecipeReportPort.ReportedPost;
import com.remake.share.application.port.out.SharedRecipePhotoDeletionPort;
import com.remake.share.domain.SharedRecipe;
import com.remake.share.domain.SharedRecipeReportResult;
import com.remake.share.domain.UserSanctionPolicy;
import com.remake.subscription.application.port.in.EndSubscriptionForAccountBanUseCase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
class SharedRecipeReportHandlingService implements HandleSharedRecipeReportUseCase {
	private final ManageSharedRecipePort posts;
	private final ManageSharedRecipeReportPort reports;
	private final SharedRecipePhotoDeletionPort pending;
	private final SharedRecipePhotoDeletionService cleanup;
	private final CheckUserSanctionUseCase sanctions;
	private final EndSubscriptionForAccountBanUseCase endSubscriptionForAccountBan;
	private final Clock clock;

	@Override
	@Transactional
	public Result handle(Long adminId, Long sharedRecipeId, SharedRecipeReportResult result) {
		if (adminId == null || adminId <= 0 || sharedRecipeId == null || sharedRecipeId <= 0 || result == null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		// 작성자 삭제와 같은 순서(공통 키 → 글 행)로 잠가 교착을 막는다. 그다음 작성자 회원 행을 잠근다.
		posts.lockDeletionAndSettlement();
		ReportedPost post = reports.lockReportedPost(sharedRecipeId)
				.filter(p -> p.reportCount() > 0)
				.orElseThrow(() -> new BusinessException(ErrorCode.REPORT_NOT_FOUND));
		if (post.pendingCount() == 0) {
			throw new BusinessException(ErrorCode.REPORT_ALREADY_HANDLED);
		}
		LocalDateTime now = LocalDateTime.now(clock);
		UserSanctionPolicy.Step step = null;
		if (result != SharedRecipeReportResult.NO_ISSUE) {
			step = UserSanctionPolicy.next(reports.lockAuthorAndCountSanctions(post.authorId())).orElse(null);
		}
		if (step != null) {
			reports.saveSanction(post.authorId(), sharedRecipeId, adminId, step, now);
			// 계정 정지면 같은 트랜잭션에서 구독을 즉시 끊고(#547), 커밋 뒤 정지 캐시를 비운다(#549)
			if (step.type() == UserSanctionPolicy.Type.ACCOUNT_BAN) {
				Long authorId = post.authorId();
				endSubscriptionForAccountBan.endForAccountBan(authorId);
				TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
					@Override
					public void afterCommit() {
						sanctions.evictAccountBanCache(authorId);
					}
				});
			}
		}
		applyToPost(post, result, now);
		reports.markReportsDone(sharedRecipeId, result, adminId, now);
		return new Result(result, step == null ? null
				: new Sanction(step.level(), step.type(), step.endsAt(now)));
	}

	private void applyToPost(ReportedPost post, SharedRecipeReportResult result, LocalDateTime now) {
		if (result == SharedRecipeReportResult.VIOLATION && post.status() == SharedRecipe.Status.VISIBLE) {
			reports.hidePost(post.id(), now);
		}
		if (result == SharedRecipeReportResult.DELETED && post.status() != SharedRecipe.Status.DELETED) {
			// 작성자 삭제와 같은 방식: 키를 같은 트랜잭션에 남기고 커밋 후 파일을 지운다.
			String key = post.imageKey();
			if (key != null) { pending.enqueue(key); }
			posts.markDeleted(post.id(), now);
			if (key == null) { return; }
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
}
