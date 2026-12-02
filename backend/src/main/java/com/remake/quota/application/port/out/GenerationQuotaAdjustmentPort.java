package com.remake.quota.application.port.out;

import java.time.LocalDateTime;

public interface GenerationQuotaAdjustmentPort {

	boolean userExists(Long userId);

	/** soft-delete(deleted_at)된 탈퇴 회원인지. */
	boolean isWithdrawn(Long userId);

	/** 운영자 조정 한 건을 남긴다. amount가 양수면 증가(remaining = amount), 음수면 감소 기록(remaining = 0). */
	void addAdjustment(Long userId, Long adminId, int amount, String reason, LocalDateTime now,
			LocalDateTime expiresAt);

	/**
	 * 만료 전 지급 건에서 count만큼 남은 횟수를 뺀다. 만료가 가까운 건부터 쓴다.
	 * 회원 잠금 안에서 호출해야 한다.
	 */
	void deductNearestExpiry(Long userId, int count, LocalDateTime now);
}
