package com.remake.admin.adapter.in.web;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.remake.admin.application.port.in.GetAdminDashboardUseCase;

/** API 61 대시보드. 비율은 분모가 0이면 null이다. */
public record AdminDashboardResponse(
		NorthStar northStar,
		long pendingReportCount,
		DiscardedAmount discardedAmount,
		List<AdminMetricCardResponse> kpis,
		List<Anomaly> anomalies) {

	public static AdminDashboardResponse from(GetAdminDashboardUseCase.Dashboard dashboard) {
		return new AdminDashboardResponse(
				NorthStar.from(dashboard.northStar()),
				dashboard.pendingReportCount(),
				new DiscardedAmount(dashboard.discardedAmount().amount(), dashboard.discardedAmount().noPriceCount()),
				dashboard.kpis().stream()
						.map(kpi -> new AdminMetricCardResponse(kpi.metricId(), kpi.name(), kpi.value(), kpi.target(),
								kpi.achieved()))
						.toList(),
				dashboard.anomalies().stream()
						.map(anomaly -> new Anomaly(anomaly.metric(), anomaly.recentValue(), anomaly.usualValue(),
								anomaly.message()))
						.toList());
	}

	public record NorthStar(BigDecimal rate, BigDecimal diffFromLastWeek, List<WeekRate> weekly) {

		static NorthStar from(GetAdminDashboardUseCase.NorthStar northStar) {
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
