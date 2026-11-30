package com.remake.auth.application.port.out;

import java.time.LocalDateTime;

import com.remake.auth.domain.RefreshToken;

public interface SaveRefreshTokenPort {

	RefreshToken save(RefreshToken token);

	void deleteByTokenHash(String tokenHash);

	void deleteAllByUserId(Long userId);

	int deleteExpiredAtOrBefore(LocalDateTime cutoff);
}
