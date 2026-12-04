package com.remake.quota.application.service;

import java.time.Clock;
import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.quota.application.port.in.AdjustGenerationQuotaUseCase;
import com.remake.quota.application.port.out.GenerationQuotaAdjustmentPort;
import com.remake.quota.application.port.out.RecipeRewardPort;
import com.remake.quota.application.port.out.UsageLogPort;
import com.remake.share.application.port.in.CheckUserSanctionUseCase;
import com.remake.user.application.port.in.GetUserUseCase;
import com.remake.user.domain.User;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class GenerationQuotaAdjustmentService implements AdjustGenerationQuotaUseCase {
	private static final int REASON_MAX_LENGTH = 255;
	private final UsageLogPort usageLogs;
	private final RecipeRewardPort rewards;
	private final GenerationQuotaAdjustmentPort adjustments;
	private final GetUserUseCase users;
	private final CheckUserSanctionUseCase sanctions;
	private final Clock clock;

	@Override
	@Transactional
	public int adjust(Long adminId, Long userId, int delta, String reason) {
		if (adminId == null || adminId <= 0 || userId == null || userId <= 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		if (reason == null || reason.isBlank()) {
			throw new BusinessException(ErrorCode.ADMIN_REASON_REQUIRED);
		}
		String trimmed = reason.strip();
		if (trimmed.length() > REASON_MAX_LENGTH) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		if (delta == 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		// 생성 차감과 같은 회원 잠금을 쓴다. 조정과 차감이 동시에 같은 행을 빼지 않게 한다.
		usageLogs.lockUser(userId);
		User user = users.getUser(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
		// 화면(#437)과 같게 계정 정지·탈퇴 회원은 조정하지 않는다(#482).
		// 존재·탈퇴는 user UseCase로 보고, 비 ADMIN 접근용 FORBIDDEN과 구분하려고 QUOTA_ADJUST_NOT_ALLOWED를 쓴다.
		if (!user.isActive() || sanctions.isAccountSuspended(userId)) {
			throw new BusinessException(ErrorCode.QUOTA_ADJUST_NOT_ALLOWED);
		}
		LocalDateTime now = LocalDateTime.now(clock);
		if (delta < 0) {
			if (-delta > rewards.remaining(userId, now)) {
				throw new BusinessException(ErrorCode.INVALID_INPUT);
			}
			adjustments.deductNearestExpiry(userId, -delta, now);
		}
		adjustments.addAdjustment(userId, adminId, delta, trimmed, now, now.plusMonths(1));
		return rewards.remaining(userId, now);
	}
}
