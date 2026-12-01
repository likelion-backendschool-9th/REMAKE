package com.remake.share.adapter.in.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.remake.global.config.OpenApiConfig;
import com.remake.share.application.port.in.GetAdminWeeklyRewardsUseCase;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import lombok.RequiredArgsConstructor;

@Tag(name = "운영자 주간 랭킹·보상")
@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
@RestController
@RequestMapping("/api/v1/admin/weekly-rewards")
@RequiredArgsConstructor
public class AdminWeeklyRewardController {
	private final GetAdminWeeklyRewardsUseCase weeklyRewards;

	@Operation(summary = "주간 랭킹·보상 조회", description = "선택한 주의 상위 3개와 보상 이력입니다. week를 생략하면 지난주입니다. weeks는 확정을 마친 주(최신순)이고, history는 그 주들의 지급 결과입니다. 아직 확정하지 않은 주는 top이 비고 grantedAt이 null입니다. reward는 순위별 보상 횟수이고 granted는 실제 지급 여부입니다(탈퇴한 작성자는 지급하지 않습니다). 작성자가 삭제한 글은 title이 null입니다. ADMIN 권한이 필요합니다.")
	@GetMapping
	public GetAdminWeeklyRewardsUseCase.AdminWeeklyRewards get(
			@Parameter(description = "주 시작일(월요일), YYYY-MM-DD. 생략하면 지난주", example = "2026-11-23")
			@RequestParam(required = false) String week) {
		return weeklyRewards.getWeeklyRewards(week);
	}
}
