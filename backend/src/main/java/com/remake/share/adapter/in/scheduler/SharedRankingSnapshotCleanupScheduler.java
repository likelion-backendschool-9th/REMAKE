package com.remake.share.adapter.in.scheduler;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.remake.share.application.port.in.GetSharedRecipeRankingUseCase;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class SharedRankingSnapshotCleanupScheduler {
	private final GetSharedRecipeRankingUseCase rankings;

	@Scheduled(cron = "0 15 * * * *", zone = "Asia/Seoul")
	void cleanUp() {
		rankings.deleteExpiredSnapshots();
	}
}
