package com.remake.monitoring.adapter.in.web;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import com.remake.monitoring.application.port.in.GetMetricsUseCase;

import io.swagger.v3.oas.annotations.media.Schema;

/** API 63 지표 탭. tables.rows는 탭마다 열이 달라 맵으로 둔다. daily는 오늘을 포함한 7일이다. */
@Schema(name = "AdminMetricsResponse")
public record MetricsResponse(
		List<MetricCardResponse> cards,
		List<Table> tables,
		List<DailyPoint> daily) {

	public static MetricsResponse from(GetMetricsUseCase.Metrics metrics) {
		return new MetricsResponse(
				metrics.cards().stream()
						.map(card -> new MetricCardResponse(card.metricId(), card.name(), card.value(),
								card.target(), card.achieved()))
						.toList(),
				metrics.tables().stream().map(table -> new Table(table.key(), table.rows())).toList(),
				metrics.daily().stream().map(point -> new DailyPoint(point.date(), point.value())).toList());
	}

	public record Table(String key, List<Map<String, Object>> rows) {
	}

	public record DailyPoint(LocalDate date, BigDecimal value) {
	}
}
