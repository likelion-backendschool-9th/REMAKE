package com.remake.auth.adapter.in.web;

import com.remake.auth.application.port.in.ReportTestBugUseCase;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 테스트 버그 신고 요청(#460). 회차는 보내지 않는다. 서버가 오늘 날짜로 정한다. */
public record TestBugReportCreateRequest(
		@Schema(description = "심각도(critical 앱을 못 쓰겠어요, high 이 기능을 못 끝냈어요, medium 되기는 하는데 이상해요, low 글자나 모양이 이상해요)", example = "high")
		@NotBlank @Size(max = 10) String severity,
		@Schema(description = "신고한 페이지 주소. '/'로 시작한다. 최대 300자", example = "/user/receipt/scan/result")
		@NotBlank @Size(max = 300) @Pattern(regexp = NO_NUL_REGEX, message = "사용할 수 없는 문자가 들어 있습니다.") String pagePath,
		@Schema(description = "무슨 일이 있었는지. 최대 500자", example = "등록하기를 눌렀는데 아무 반응이 없어요")
		@NotNull @Size(max = 500) @Pattern(regexp = NO_NUL_REGEX, message = "사용할 수 없는 문자가 들어 있습니다.") String content) {

	/** NUL 문자(\u0000)는 PostgreSQL이 문자열로 저장하지 못해 검사 없이 DB까지 가면 500이 된다 */
	private static final String NO_NUL_REGEX = "[^\\u0000]*";

	ReportTestBugUseCase.Command toCommand(Long userId) {
		return new ReportTestBugUseCase.Command(userId, severity, pagePath, content);
	}
}
