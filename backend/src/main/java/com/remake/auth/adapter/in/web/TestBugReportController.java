package com.remake.auth.adapter.in.web;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.remake.auth.application.port.in.ReportTestBugUseCase;
import com.remake.global.config.OpenApiConfig;
import com.remake.global.web.LoginUserId;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 1·2차 테스트 버그 신고(#460). 테스트 계정만 쓸 수 있다. */
@Tag(name = "테스트 버그 신고")
@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
@RestController
@RequiredArgsConstructor
public class TestBugReportController {

	private final ReportTestBugUseCase reportTestBugUseCase;

	@Operation(operationId = "createTestBugReport", summary = "테스트 버그 신고 저장", description = "테스터가 화면에서 남긴 버그 신고를 한 건 저장합니다. 회차는 서버가 오늘 날짜로 정합니다. 테스트 계정이 아니면 NOT_FOUND입니다. 내용은 이용 기록 이벤트로 남기지 않습니다.")
	@PostMapping("/api/v1/user/test-bug-reports")
	@ResponseStatus(HttpStatus.CREATED)
	public TestBugReportResponse create(@LoginUserId Long userId, @Valid @RequestBody TestBugReportCreateRequest request) {
		return TestBugReportResponse.from(reportTestBugUseCase.report(request.toCommand(userId)));
	}
}
