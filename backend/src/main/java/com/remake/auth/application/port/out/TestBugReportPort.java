package com.remake.auth.application.port.out;

import java.time.LocalDateTime;

import com.remake.auth.domain.TestBugSeverity;

/** 테스트 버그 신고(test_bug_reports) 저장(#460). */
public interface TestBugReportPort {

	/** 신고 한 건을 넣는다. 생성 시각은 JPA 감사가 Clock으로 넣는다. */
	Saved save(Long userId, int round, TestBugSeverity severity, String pagePath, String content);

	record Saved(Long id, LocalDateTime createdAt) {
	}
}
