package com.remake.auth.domain;

import java.util.Arrays;
import java.util.Optional;

/**
 * 테스트 버그 신고의 심각도(#460). 코드는 DB(test_bug_reports.severity)에 그대로 저장한다.
 * 화면 문구와 기준은 #369에서 확정한 것과 같다.
 */
public enum TestBugSeverity {
	/** 앱을 못 쓰겠어요 */
	CRITICAL("critical"),
	/** 이 기능을 못 끝냈어요 */
	HIGH("high"),
	/** 되기는 하는데 이상해요 */
	MEDIUM("medium"),
	/** 글자나 모양이 이상해요 */
	LOW("low");

	private final String code;

	TestBugSeverity(String code) {
		this.code = code;
	}

	public String code() {
		return code;
	}

	public static Optional<TestBugSeverity> findByCode(String code) {
		return Arrays.stream(values()).filter(severity -> severity.code.equals(code)).findFirst();
	}
}
