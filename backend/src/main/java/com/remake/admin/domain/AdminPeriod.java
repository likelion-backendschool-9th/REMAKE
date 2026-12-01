package com.remake.admin.domain;

import java.time.Clock;
import java.time.LocalDate;

/**
 * 운영 지표 기간. 시각은 주입한 Clock의 한국 로컬 날짜다.
 * TODAY는 오늘 0시부터 내일 0시 전, LAST_7_DAYS·LAST_30_DAYS는 오늘 0시 전까지다.
 */
public enum AdminPeriod {
	TODAY,
	LAST_7_DAYS,
	LAST_30_DAYS;

	public AdminTimeRange range(Clock clock) {
		LocalDate today = LocalDate.now(clock);
		return switch (this) {
			case TODAY -> new AdminTimeRange(today.atStartOfDay(), today.plusDays(1).atStartOfDay());
			case LAST_7_DAYS -> new AdminTimeRange(today.minusDays(7).atStartOfDay(), today.atStartOfDay());
			case LAST_30_DAYS -> new AdminTimeRange(today.minusDays(30).atStartOfDay(), today.atStartOfDay());
		};
	}
}
