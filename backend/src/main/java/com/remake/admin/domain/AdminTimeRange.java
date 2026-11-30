package com.remake.admin.domain;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 지표 조회 구간. [from, to) 이고 시각은 한국 로컬 타임스탬프다. */
public record AdminTimeRange(LocalDateTime from, LocalDateTime to) {

	public AdminTimeRange previous() {
		Duration length = Duration.between(from, to);
		return new AdminTimeRange(from.minus(length), from);
	}

	public LocalDate startDate() {
		return from.toLocalDate();
	}
}
