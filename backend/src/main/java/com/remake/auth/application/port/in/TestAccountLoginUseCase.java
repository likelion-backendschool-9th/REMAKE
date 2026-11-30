package com.remake.auth.application.port.in;

import java.time.Instant;

/** 테스트 계정 로그인. 소셜 로그인 없이 고정 계정(TestAccount)과 서버 설정의 공용 비밀번호로 로그인한다. */
public interface TestAccountLoginUseCase {

	record Command(String loginId, String passcode) {
	}

	record Result(boolean onboardingCompleted, String accessToken, String refreshToken, Instant refreshExpiresAt) {
	}

	Result login(Command command);
}
