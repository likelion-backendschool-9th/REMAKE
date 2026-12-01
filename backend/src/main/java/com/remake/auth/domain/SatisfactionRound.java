package com.remake.auth.domain;

import java.time.LocalDate;

/**
 * 만족도 점수의 회차. 클라이언트가 보내지 않고 서버가 한국 날짜로 정한다(#441, 2026-12-01 결정).
 * 2차 시작일 전까지는 1차(12/2), 그날부터는 2차(12/7)다. 시작일은 remake.test-account.second-round-start 설정이다.
 */
public final class SatisfactionRound {

	public static final int FIRST = 1;
	public static final int SECOND = 2;

	private SatisfactionRound() {
	}

	public static int of(LocalDate today, LocalDate secondRoundStart) {
		return today.isBefore(secondRoundStart) ? FIRST : SECOND;
	}
}
