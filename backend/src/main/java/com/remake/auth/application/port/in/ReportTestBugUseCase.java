package com.remake.auth.application.port.in;

import java.time.LocalDateTime;

/**
 * 테스트 계정의 버그 신고 저장(#460). 보낼 때마다 새로 저장하고, 회차는 서버가 오늘 날짜로 정한다.
 */
public interface ReportTestBugUseCase {

	record Command(Long userId, String severity, String pagePath, String content) {
	}

	record Result(Long id, int round, LocalDateTime createdAt) {
	}

	Result report(Command command);
}
