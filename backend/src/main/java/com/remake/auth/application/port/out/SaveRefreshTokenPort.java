package com.remake.auth.application.port.out;

import com.remake.auth.domain.RefreshToken;

public interface SaveRefreshTokenPort {

	RefreshToken save(RefreshToken token);

	void deleteByTokenHash(String tokenHash);

	void deleteAllByUserId(Long userId);
}
