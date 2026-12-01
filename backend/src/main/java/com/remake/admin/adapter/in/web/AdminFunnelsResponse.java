package com.remake.admin.adapter.in.web;

import java.math.BigDecimal;
import java.util.List;

import com.remake.admin.application.port.in.GetAdminFunnelsUseCase;

import io.swagger.v3.oas.annotations.media.Schema;

/** API 62 퍼널. 첫 단계 rateFromPrev는 null이고, 이전 대비 70% 미만이면 dropHigh다. */
public record AdminFunnelsResponse(List<Step> core, List<Step> receipt) {

	public static AdminFunnelsResponse from(GetAdminFunnelsUseCase.Funnels funnels) {
		return new AdminFunnelsResponse(steps(funnels.core()), steps(funnels.receipt()));
	}

	private static List<Step> steps(List<GetAdminFunnelsUseCase.Step> steps) {
		return steps.stream()
				.map(step -> new Step(step.step(), step.eventName(), step.userCount(), step.rateFromPrev(),
						step.dropHigh()))
				.toList();
	}

	@Schema(name = "AdminFunnelStep")
	public record Step(int step, String eventName, long userCount, BigDecimal rateFromPrev, boolean dropHigh) {
	}
}
