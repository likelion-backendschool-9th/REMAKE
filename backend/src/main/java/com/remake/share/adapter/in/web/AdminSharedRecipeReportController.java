package com.remake.share.adapter.in.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.remake.global.config.OpenApiConfig;
import com.remake.global.web.LoginUserId;
import com.remake.share.application.port.in.GetAdminSharedRecipeReportUseCase;
import com.remake.share.application.port.in.GetAdminSharedRecipeReportsUseCase;
import com.remake.share.application.port.in.HandleSharedRecipeReportUseCase;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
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
	private final GetAdminSharedRecipeReportsUseCase reportList;
	private final GetAdminSharedRecipeReportUseCase reportDetail;
	private final HandleSharedRecipeReportUseCase handleReport;

	@Operation(summary = "신고 목록", description = "글 단위로 묶은 신고 목록입니다. status=PENDING은 대기 신고가 있는 글, DONE은 처리가 끝난 글입니다. 신고 많은 순으로 정렬합니다. pendingCount는 대기 신고가 있는 글 수로 메뉴 숫자와 같습니다. ADMIN 권한이 필요합니다.")
	@GetMapping
	public GetAdminSharedRecipeReportsUseCase.AdminReportList list(
			@Parameter(schema = @Schema(allowableValues = {"PENDING", "DONE"}, defaultValue = "PENDING"))
			@RequestParam(defaultValue = "PENDING") String status,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return reportList.getReports(status, page, size);
	}

	@Operation(summary = "신고 상세", description = "글의 내용(사진은 공개 글만), 신고 목록, 작성자의 위반 수와 현재 제재, 다음 위반 시 적용될 제재와 최근 처리 결과를 반환합니다. 신고가 한 건도 없으면 404입니다. ADMIN 권한이 필요합니다.")
	@GetMapping("/{sharedRecipeId}")
	public GetAdminSharedRecipeReportUseCase.AdminReportDetail detail(@LoginUserId Long adminId,
			@PathVariable Long sharedRecipeId) {
		return reportDetail.getReport(adminId, sharedRecipeId);
	}

	@Operation(summary = "신고 처리", description = "글의 대기 신고를 모두 처리합니다. VIOLATION은 숨김과 다음 제재, NO_ISSUE는 변경 없음, DELETED는 삭제와 다음 제재입니다. 대기 신고가 없으면 409, 신고가 한 번도 없으면 404입니다. ADMIN 권한이 필요합니다.")
	@PatchMapping("/{sharedRecipeId}")
	public HandleSharedRecipeReportUseCase.Result handle(@LoginUserId Long adminId,
			@PathVariable Long sharedRecipeId, @Valid @RequestBody HandleSharedRecipeReportRequest request) {
		return handleReport.handle(adminId, sharedRecipeId, request.result());
	}
}
