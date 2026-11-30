package com.remake.user.domain;

/** 로그인 제공자. DB·이벤트·API path와 같은 이름을 쓴다. */
public enum AuthProvider {
	KAKAO,
	NAVER,
	GOOGLE,
	/**
	 * 1·2차 테스트용 고정 계정(TestAccount). 소셜 로그인이 아니라 API path(/oauth/{provider})로는 받지 않고,
	 * 로그인 이벤트(E09·E10·E11)의 provider 값(kakao/naver/google)에도 쓰지 않는다.
	 */
	TEST;

	public String wireName() {
		return name().toLowerCase();
	}

	/** 소셜 로그인 path의 제공자. 테스트 계정(TEST)은 소셜 로그인이 아니므로 null이다. */
	public static AuthProvider fromPath(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		try {
			AuthProvider provider = AuthProvider.valueOf(value.trim().toUpperCase());
			return provider == TEST ? null : provider;
		} catch (IllegalArgumentException ex) {
			return null;
		}
	}
}
