package com.remake.auth.application.service;

import java.time.Clock;
import java.time.LocalDate;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.auth.application.port.in.ReportTestBugUseCase;
import com.remake.auth.application.port.out.TestBugReportPort;
import com.remake.auth.domain.SatisfactionRound;
import com.remake.auth.domain.TestBugSeverity;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.user.application.port.in.GetUserUseCase;
import com.remake.user.domain.AuthProvider;
import com.remake.user.domain.User;

/**
 * 1·2차 테스트 버그 신고(#460). 테스트 계정(provider TEST)만 쓸 수 있고, 아니면 기능이 없는 것처럼 NOT_FOUND다(만족도 점수 #441과 같다).
 * 없는 심각도, 비어 있거나 {@value #MAX_CONTENT_LENGTH}자를 넘는 내용, '/'로 시작하지 않는 주소, NUL 문자는 INVALID_INPUT이다.
 * 회차는 만족도 점수와 같은 기준(SatisfactionRound)으로 정한다. 이용 기록 이벤트는 남기지 않고, 내용은 이벤트·AI로 보내지 않는다.
 */
@Service
public class TestBugReportService implements ReportTestBugUseCase {

	/** 신고 내용 글자 수 한도(시트 입력칸과 같다) */
	static final int MAX_CONTENT_LENGTH = 500;
	/** 신고한 페이지 주소 글자 수 한도. 프론트가 이 길이로 잘라 보낸다 */
	static final int MAX_PAGE_PATH_LENGTH = 300;

	private final GetUserUseCase getUserUseCase;
	private final TestBugReportPort testBugReportPort;
	private final Clock clock;
	private final LocalDate secondRoundStart;

	public TestBugReportService(GetUserUseCase getUserUseCase, TestBugReportPort testBugReportPort, Clock clock,
			@Value("${remake.test-account.second-round-start:2026-12-07}") String secondRoundStart) {
		this.getUserUseCase = getUserUseCase;
		this.testBugReportPort = testBugReportPort;
		this.clock = clock;
		this.secondRoundStart = LocalDate.parse(secondRoundStart);
	}

	@Override
	@Transactional
	public Result report(Command command) {
		requireTestAccount(command.userId());
		TestBugSeverity severity = TestBugSeverity.findByCode(command.severity())
				.orElseThrow(() -> new BusinessException(ErrorCode.INVALID_INPUT, "알 수 없는 심각도입니다."));
		String content = validateContent(command.content());
		String pagePath = validatePagePath(command.pagePath());
		int round = SatisfactionRound.of(LocalDate.now(clock), secondRoundStart);
		TestBugReportPort.Saved saved = testBugReportPort.save(command.userId(), round, severity, pagePath, content);
		return new Result(saved.id(), round, saved.createdAt());
	}

	private void requireTestAccount(Long userId) {
		User user = getUserUseCase.getUser(userId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
		if (!user.isActive() || user.provider() != AuthProvider.TEST) {
			throw new BusinessException(ErrorCode.NOT_FOUND);
		}
	}

	private String validateContent(String raw) {
		String content = raw == null ? "" : raw.strip();
		if (content.isEmpty()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "무슨 일이 있었는지 적어 주세요.");
		}
		if (content.length() > MAX_CONTENT_LENGTH) {
			throw new BusinessException(ErrorCode.INVALID_INPUT,
					"신고 내용은 " + MAX_CONTENT_LENGTH + "자까지 쓸 수 있습니다.");
		}
		if (content.indexOf('\u0000') >= 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "사용할 수 없는 문자가 들어 있습니다.");
		}
		return content;
	}

	private String validatePagePath(String raw) {
		String pagePath = raw == null ? "" : raw.strip();
		if (!pagePath.startsWith("/") || pagePath.length() > MAX_PAGE_PATH_LENGTH
				|| pagePath.indexOf('\u0000') >= 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "페이지 주소가 올바르지 않습니다.");
		}
		return pagePath;
	}
}
