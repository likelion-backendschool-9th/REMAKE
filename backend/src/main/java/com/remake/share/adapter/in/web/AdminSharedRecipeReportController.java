package com.remake.share.adapter.in.web;

import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.remake.global.config.OpenApiConfig;
import com.remake.global.web.LoginUserId;
import com.remake.share.application.port.in.HandleSharedRecipeReportUseCase;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

@Tag(name = "운영자 신고 처리")
@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
@RestController
@RequestMapping("/api/v1/admin/reports")
@RequiredArgsConstructor
public class AdminSharedRecipeReportController {
	private final HandleSharedRecipeReportUseCase handleReport;

	@Operation(summary = "신고 처리", description = "글의 대기 신고를 모두 처리합니다. VIOLATION은 숨김과 다음 제재, NO_ISSUE는 변경 없음, DELETED는 삭제와 다음 제재입니다. 대기 신고가 없으면 409, 신고가 한 번도 없으면 404입니다. ADMIN 권한이 필요합니다.")
	@PatchMapping("/{sharedRecipeId}")
	public HandleSharedRecipeReportUseCase.Result handle(@LoginUserId Long adminId,
			@PathVariable Long sharedRecipeId, @Valid @RequestBody HandleSharedRecipeReportRequest request) {
		return handleReport.handle(adminId, sharedRecipeId, request.result());
	}
}
