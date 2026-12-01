package com.remake.admin.adapter.in.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.remake.admin.application.port.in.GetAdminDashboardUseCase;
import com.remake.admin.application.port.in.GetAdminFunnelsUseCase;
import com.remake.admin.application.port.in.GetAdminMetricsUseCase;
import com.remake.admin.application.port.in.SearchAdminEventsUseCase;
import com.remake.global.common.PageResponse;
import com.remake.global.config.OpenApiConfig;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** 운영 모니터링. 권한은 Security의 /api/v1/admin/** ADMIN 규칙이 막는다. */
@Tag(name = "운영 모니터링")
@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminMonitoringController {

	private final GetAdminDashboardUseCase dashboard;
	private final GetAdminFunnelsUseCase funnels;
	private final GetAdminMetricsUseCase metrics;
	private final SearchAdminEventsUseCase events;

	@Operation(summary = "운영 대시보드", description = "북극성, 대기 신고, 폐기 금액, KPI, 이상 징후. period 기본값은 LAST_7_DAYS, excludeSeed 기본값은 true.")
	@GetMapping("/dashboard")
	public AdminDashboardResponse dashboard(
			@RequestParam(required = false) String period,
			@RequestParam(defaultValue = "true") boolean excludeSeed) {
		return AdminDashboardResponse.from(dashboard.getDashboard(period, excludeSeed));
	}

	@Operation(summary = "핵심·영수증 퍼널", description = "고유 사용자 수. 이전 단계 대비 70% 미만이면 dropHigh.")
	@GetMapping("/funnels")
	public AdminFunnelsResponse funnels(
			@RequestParam(required = false) String period,
			@RequestParam(defaultValue = "true") boolean excludeSeed) {
		return AdminFunnelsResponse.from(funnels.getFunnels(period, excludeSeed));
	}

	@Operation(summary = "기능별 지표 탭", description = "tab은 registration, consumption, ai, meal-plan-cart, shared, retention, cost, error.")
	@GetMapping("/metrics/{tab}")
	public AdminMetricsResponse metrics(
			@PathVariable String tab,
			@RequestParam(required = false) String period,
			@RequestParam(defaultValue = "true") boolean excludeSeed) {
		return AdminMetricsResponse.from(metrics.getMetrics(tab, period, excludeSeed));
	}

	@Operation(summary = "이벤트 로그 검색", description = "occurredAt, id 내림차순. 회원은 번호만 반환한다.")
	@GetMapping("/events")
	public PageResponse<AdminEventResponse> events(
			@RequestParam(required = false) String name,
			@RequestParam(required = false) Long userId,
			@RequestParam(required = false) String source,
			@RequestParam(defaultValue = "true") boolean excludeSeed,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		PageResponse<SearchAdminEventsUseCase.EventItem> result = events.search(name, userId, source, excludeSeed, page,
				size);
		return new PageResponse<>(result.content().stream().map(AdminEventResponse::from).toList(), result.page(),
				result.size(), result.totalElements(), result.hasNext());
	}
}
