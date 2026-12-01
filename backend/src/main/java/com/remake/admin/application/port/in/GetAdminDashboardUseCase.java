package com.remake.admin.application.port.in;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** 운영 대시보드(API 61). period가 비어 있으면 LAST_7_DAYS. 잘못된 period는 INVALID_INPUT. */
public interface GetAdminDashboardUseCase {

	Dashboard getDashboard(String period, boolean excludeSeed);

	record Dashboard(
			NorthStar northStar,
			long pendingReportCount,
			DiscardedAmount discardedAmount,
			List<Kpi> kpis,
			List<Anomaly> anomalies) {
	}

	record NorthStar(BigDecimal rate, BigDecimal diffFromLastWeek, List<WeekRate> weekly) {
	}

	record WeekRate(LocalDate weekStart, BigDecimal rate) {
	}

	record DiscardedAmount(BigDecimal amount, long noPriceCount) {
	}

	record Kpi(String metricId, String name, BigDecimal value, BigDecimal target, Boolean achieved) {
	}

	record Anomaly(String metric, BigDecimal recentValue, BigDecimal usualValue, String message) {
	}
}
