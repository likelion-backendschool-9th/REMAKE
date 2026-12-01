package com.remake.admin.adapter.in.web;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import com.remake.admin.application.port.in.GetAdminMetricsUseCase;

/** API 63 지표 탭. tables.rows는 탭마다 열이 달라 맵으로 둔다. daily는 오늘을 포함한 7일이다. */
public record AdminMetricsResponse(
		List<AdminMetricCardResponse> cards,
		List<Table> tables,
		List<DailyPoint> daily) {

	public static AdminMetricsResponse from(GetAdminMetricsUseCase.Metrics metrics) {
		return new AdminMetricsResponse(
				metrics.cards().stream()
						.map(card -> new AdminMetricCardResponse(card.metricId(), card.name(), card.value(),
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
