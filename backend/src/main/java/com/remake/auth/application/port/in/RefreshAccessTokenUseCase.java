package com.remake.auth.application.port.in;

import java.time.Instant;

public interface RefreshAccessTokenUseCase {

	/** refreshExpiresAt: 리프레시 토큰 만료 시각. 액세스 쿠키 수명을 여기에 맞춘다(#691). */
	record Result(String accessToken, Instant refreshExpiresAt) {
	}

	Result refresh(String refreshToken);
}
