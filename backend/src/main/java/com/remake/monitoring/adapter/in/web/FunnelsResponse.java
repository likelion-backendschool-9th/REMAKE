package com.remake.monitoring.adapter.in.web;

import java.math.BigDecimal;
import java.util.List;

import com.remake.monitoring.application.port.in.GetFunnelsUseCase;

import io.swagger.v3.oas.annotations.media.Schema;

/** API 62 퍼널. 첫 단계 rateFromPrev는 null이고, 이전 대비 70% 미만이면 dropHigh다. */
@Schema(name = "AdminFunnelsResponse")
public record FunnelsResponse(List<Step> core, List<Step> receipt) {

	public static FunnelsResponse from(GetFunnelsUseCase.Funnels funnels) {
		return new FunnelsResponse(steps(funnels.core()), steps(funnels.receipt()));
	}

	private static List<Step> steps(List<GetFunnelsUseCase.Step> steps) {
		return steps.stream()
				.map(step -> new Step(step.step(), step.eventName(), step.userCount(), step.rateFromPrev(),
						step.dropHigh()))
				.toList();
	}

	@Schema(name = "AdminFunnelStep")
	public record Step(int step, String eventName, long userCount, BigDecimal rateFromPrev, boolean dropHigh) {
	}
}
