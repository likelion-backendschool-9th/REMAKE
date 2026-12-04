package com.remake.user.adapter.in.web;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.remake.global.config.OpenApiConfig;
import com.remake.global.web.LoginUserId;
import com.remake.quota.application.port.in.AdjustGenerationQuotaUseCase;
import com.remake.user.application.port.in.GetAdminUserUseCase;
import com.remake.user.application.port.in.GetAdminUsersUseCase;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

@Tag(name = "운영자 사용자 관리")
@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
public class AdminUserController {
	private final GetAdminUsersUseCase userList;
	private final GetAdminUserUseCase userDetail;
	private final AdjustGenerationQuotaUseCase quotaAdjustment;

	@Operation(summary = "사용자 목록", description = "회원 번호 순(최신 가입 먼저)으로 보여 줍니다. filter=SANCTIONED는 지금 유효한 제재가 있는 회원만, userId는 회원 번호 정확히 일치 검색입니다. 이메일·소셜 ID는 반환하지 않습니다. ADMIN 권한이 필요합니다.")
	@GetMapping
	public GetAdminUsersUseCase.AdminUserPage list(
			@Parameter(schema = @Schema(allowableValues = {"ALL", "SANCTIONED"}, defaultValue = "ALL"))
			@RequestParam(defaultValue = "ALL") String filter,
			@RequestParam(required = false) Long userId,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return userList.getUsers(filter, userId, page, size);
	}

	@Operation(summary = "사용자 상세", description = "오늘·보상 잔여 생성 횟수, 현재 제재와 제재 이력을 보여 줍니다. blocked는 유효한 계정 정지가 있다는 뜻입니다. 없는 회원 번호는 404입니다. ADMIN 권한이 필요합니다.")
	@GetMapping("/{userId}")
	public GetAdminUserUseCase.AdminUserDetail detail(@PathVariable Long userId) {
		return userDetail.getUser(userId);
	}

	@Operation(summary = "보상 생성 횟수 조정", description = "보상 생성 횟수를 늘리거나 줄입니다. 사유는 필수이고 delta는 0이 아니어야 합니다. 감소는 보상 잔여를 넘을 수 없습니다. 계정 정지·탈퇴 회원은 403 QUOTA_ADJUST_NOT_ALLOWED입니다. 조정 행은 처리자와 사유와 함께 남깁니다. ADMIN 권한이 필요합니다.")
	@PostMapping("/{userId}/generation-quota-adjustments")
	@ResponseStatus(HttpStatus.CREATED)
	public GenerationQuotaAdjustmentResponse adjustQuota(@LoginUserId Long adminId, @PathVariable Long userId,
			@Valid @RequestBody GenerationQuotaAdjustmentRequest request) {
		return new GenerationQuotaAdjustmentResponse(
				quotaAdjustment.adjust(adminId, userId, request.delta(), request.reason()));
	}

	public record GenerationQuotaAdjustmentResponse(int rewardRemaining) { }
}
