package com.remake.auth.adapter.in.web;

import java.time.LocalDateTime;

import com.remake.auth.application.port.in.ReportTestBugUseCase;

import io.swagger.v3.oas.annotations.media.Schema;

/** 저장한 테스트 버그 신고(#460). */
public record TestBugReportResponse(
		@Schema(description = "신고 ID", example = "1") Long id,
		@Schema(description = "회차. 서버가 한국 날짜로 정한다(1차 12/2, 2차 12/7부터)", example = "1") int round,
		@Schema(description = "저장 시각(한국 시각)", example = "2026-12-02T10:15:30+09:00") LocalDateTime createdAt) {

	static TestBugReportResponse from(ReportTestBugUseCase.Result result) {
		return new TestBugReportResponse(result.id(), result.round(), result.createdAt());
	}
}
