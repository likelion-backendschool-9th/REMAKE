package com.remake.monitoring.adapter.in.web;

import java.math.BigDecimal;

import io.swagger.v3.oas.annotations.media.Schema;

/** 지표 카드. value가 null이면 achieved도 null이다. 비율 목표보다 낮을수록 좋은 지표는 서비스가 방향을 정한다. */
@Schema(name = "AdminMetricCardResponse")
public record MetricCardResponse(
		String metricId,
		String name,
		BigDecimal value,
		BigDecimal target,
		Boolean achieved) {
}
