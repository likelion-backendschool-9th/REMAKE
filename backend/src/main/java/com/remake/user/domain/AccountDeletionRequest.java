package com.remake.user.domain;

import java.time.LocalDateTime;

/**
 * 계정 삭제 이메일 인증번호 한 건. 평문 번호는 갖지 않는다.
 * attempts가 {@link #MAX_WRONG_ATTEMPTS} 이상이면 그 번호는 잠긴다. 5번째로 틀린 시각(lockedAt)부터
 * {@link #LOCK_MINUTES}분 동안은 회원의 재전송·삭제 확인도 막는다(#442).
 */
public class AccountDeletionRequest {

	/** 이 횟수 이상 틀리면 DELETION_CODE_LOCKED */
	public static final int MAX_WRONG_ATTEMPTS = 5;

	/** 발송 후 유효 시간(분) */
	public static final int VALID_MINUTES = 5;

	/** 5번 틀린 뒤 재전송·삭제 확인을 막는 시간(분). 결정 #442(2026-12-01) */
	public static final int LOCK_MINUTES = 10;

	private final Long id;
	private final Long userId;
	private final String codeHash;
	private final LocalDateTime expiresAt;
	private int attempts;
	private LocalDateTime verifiedAt;
	private final LocalDateTime lockedAt;
	private final LocalDateTime createdAt;

	private AccountDeletionRequest(Long id, Long userId, String codeHash, LocalDateTime expiresAt, int attempts,
			LocalDateTime verifiedAt, LocalDateTime lockedAt, LocalDateTime createdAt) {
		this.id = id;
		this.userId = userId;
		this.codeHash = codeHash;
		this.expiresAt = expiresAt;
		this.attempts = attempts;
		this.verifiedAt = verifiedAt;
		this.lockedAt = lockedAt;
		this.createdAt = createdAt;
	}

	public static AccountDeletionRequest issue(Long userId, String codeHash, LocalDateTime expiresAt,
			LocalDateTime createdAt) {
		if (userId == null || codeHash == null || codeHash.isBlank() || expiresAt == null || createdAt == null) {
			throw new IllegalArgumentException("인증번호 요청 값이 올바르지 않습니다.");
		}
		return new AccountDeletionRequest(null, userId, codeHash, expiresAt, 0, null, null, createdAt);
	}

	public static AccountDeletionRequest restore(Long id, Long userId, String codeHash, LocalDateTime expiresAt,
			int attempts, LocalDateTime verifiedAt, LocalDateTime lockedAt, LocalDateTime createdAt) {
		return new AccountDeletionRequest(id, userId, codeHash, expiresAt, attempts, verifiedAt, lockedAt, createdAt);
	}

	/** 5번째로 틀린 시각이 lockedAt일 때, now가 아직 잠금 시간 안이면 true. lockedAt이 없으면 false. */
	public static boolean isLockActive(LocalDateTime lockedAt, LocalDateTime now) {
		return lockedAt != null && lockedAt.plusMinutes(LOCK_MINUTES).isAfter(now);
	}

	public boolean isLocked() {
		return attempts >= MAX_WRONG_ATTEMPTS;
	}

	public boolean isExpired(LocalDateTime now) {
		return !expiresAt.isAfter(now);
	}

	public boolean isVerified() {
		return verifiedAt != null;
	}

	/** 틀린 입력을 반영한다. 잠금 한도에 도달하면 true. */
	public boolean registerWrongAttempt() {
		if (isLocked() || isVerified()) {
			return isLocked();
		}
		attempts += 1;
		return isLocked();
	}

	public int remainingAttempts() {
		return Math.max(0, MAX_WRONG_ATTEMPTS - attempts);
	}

	public void markVerified(LocalDateTime verifiedAt) {
		if (verifiedAt == null) {
			throw new IllegalArgumentException("확인 시각이 필요합니다.");
		}
		this.verifiedAt = verifiedAt;
	}

	public Long id() {
		return id;
	}

	public Long userId() {
		return userId;
	}

	public String codeHash() {
		return codeHash;
	}

	public LocalDateTime expiresAt() {
		return expiresAt;
	}

	public int attempts() {
		return attempts;
	}

	public LocalDateTime verifiedAt() {
		return verifiedAt;
	}

	public LocalDateTime lockedAt() {
		return lockedAt;
	}

	public LocalDateTime createdAt() {
		return createdAt;
	}
}
