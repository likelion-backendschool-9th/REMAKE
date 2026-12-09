package com.remake.share.application.port.out;

import java.time.LocalDateTime;

public interface HourlyRecipeRankPort {
	boolean claim(LocalDateTime baselineAt, LocalDateTime createdAt);
	void capture(LocalDateTime weekStart, LocalDateTime baselineAt);
	void deleteBefore(LocalDateTime cutoff);
}
