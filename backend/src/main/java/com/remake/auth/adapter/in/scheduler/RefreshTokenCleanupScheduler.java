package com.remake.auth.adapter.in.scheduler;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.remake.auth.application.port.in.DeleteRefreshTokensForUserUseCase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 매일 새벽(한국 시간) 만료된 리프레시 토큰을 정리한다. */
@Slf4j
@Component
@RequiredArgsConstructor
class RefreshTokenCleanupScheduler {

	private final DeleteRefreshTokensForUserUseCase deleteRefreshTokensForUserUseCase;

	@Scheduled(cron = "0 40 3 * * *", zone = "Asia/Seoul")
	void purgeExpiredRefreshTokens() {
		int deleted = deleteRefreshTokensForUserUseCase.purgeExpired();
		if (deleted > 0) {
			log.info("만료 리프레시 토큰 {}건을 정리했습니다", deleted);
		}
	}
}
