package com.remake.share.adapter.in.scheduler;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.remake.share.application.port.in.CaptureHourlyRecipeRanksUseCase;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class HourlyRecipeRankScheduler {
	private final CaptureHourlyRecipeRanksUseCase ranks;

	@Scheduled(cron = "0 0 * * * *", zone = "Asia/Seoul")
	void capture() {
		ranks.capture();
	}
}
