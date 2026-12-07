package com.remake.monitoring.domain;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 지표 조회 구간. [from, to) 이고 시각은 한국 로컬 타임스탬프다. */
public record TimeRange(LocalDateTime from, LocalDateTime to) {

	public TimeRange previous() {
		Duration length = Duration.between(from, to);
		return new TimeRange(from.minus(length), from);
	}

	public LocalDate startDate() {
		return from.toLocalDate();
	}
}
