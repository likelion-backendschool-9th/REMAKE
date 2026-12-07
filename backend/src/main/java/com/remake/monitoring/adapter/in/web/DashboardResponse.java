package com.remake.monitoring.adapter.in.web;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.remake.monitoring.application.port.in.GetDashboardUseCase;

import io.swagger.v3.oas.annotations.media.Schema;

/** API 61 대시보드. 비율은 분모가 0이면 null이다. */
@Schema(name = "AdminDashboardResponse")
public record DashboardResponse(
		NorthStar northStar,
		long pendingReportCount,
		DiscardedAmount discardedAmount,
		List<MetricCardResponse> kpis,
		List<Anomaly> anomalies) {

	public static DashboardResponse from(GetDashboardUseCase.Dashboard dashboard) {
		return new DashboardResponse(
				NorthStar.from(dashboard.northStar()),
				dashboard.pendingReportCount(),
				new DiscardedAmount(dashboard.discardedAmount().amount(), dashboard.discardedAmount().noPriceCount()),
				dashboard.kpis().stream()
						.map(kpi -> new MetricCardResponse(kpi.metricId(), kpi.name(), kpi.value(), kpi.target(),
								kpi.achieved()))
						.toList(),
				dashboard.anomalies().stream()
						.map(anomaly -> new Anomaly(anomaly.metric(), anomaly.recentValue(), anomaly.usualValue(),
								anomaly.message()))
						.toList());
	}

	public record NorthStar(BigDecimal rate, BigDecimal diffFromLastWeek, List<WeekRate> weekly) {

		static NorthStar from(GetDashboardUseCase.NorthStar northStar) {
			return new NorthStar(northStar.rate(), northStar.diffFromLastWeek(), northStar.weekly().stream()
					.map(week -> new WeekRate(week.weekStart(), week.rate()))
					.toList());
		}
	}

	public record WeekRate(LocalDate weekStart, BigDecimal rate) {
	}

	public record DiscardedAmount(BigDecimal amount, long noPriceCount) {
	}

	public record Anomaly(String metric, BigDecimal recentValue, BigDecimal usualValue, String message) {
	}
}
