package com.remake.user.domain;

/** 로그인 제공자. DB·이벤트·API path와 같은 이름을 쓴다. */
public enum AuthProvider {
	KAKAO,
	NAVER,
	GOOGLE,
	/**
	 * 1·2차 사용성 테스트 때 만든 계정(#376). 테스트 계정 로그인은 지웠지만(#717) 운영 DB에 이 값의 users 행이 남아 있어
	 * 읽을 수 있게 둔다. 새로 만들지 않고, 소셜 로그인 API path(/oauth/{provider})로도 받지 않는다.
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
