package com.remake.monitoring.application.port.in;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 기능별 지표 탭(API 63). 모르는 tab은 INVALID_INPUT. */
public interface GetMetricsUseCase {

	Metrics getMetrics(String tab, String period, boolean excludeSeed);

	record Metrics(List<Card> cards, List<Table> tables, List<DailyPoint> daily) {
	}

	record Card(String metricId, String name, BigDecimal value, BigDecimal target, Boolean achieved) {
	}

	record Table(String key, List<Map<String, Object>> rows) {
	}

	record DailyPoint(LocalDate date, BigDecimal value) {
	}
}
