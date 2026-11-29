package com.remake.auth.domain;

import java.time.LocalDateTime;

public record RefreshToken(
		Long id,
		Long userId,
		String tokenHash,
		LocalDateTime expiresAt) {

	public static RefreshToken issue(Long userId, String tokenHash, LocalDateTime expiresAt) {
		return new RefreshToken(null, userId, tokenHash, expiresAt);
	}

	public boolean isValid(LocalDateTime now) {
		return expiresAt.isAfter(now);
	}
}
