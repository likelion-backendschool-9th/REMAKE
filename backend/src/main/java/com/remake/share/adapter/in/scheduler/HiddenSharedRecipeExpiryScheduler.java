package com.remake.share.adapter.in.scheduler;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import com.remake.share.application.port.in.ExpireHiddenSharedRecipesUseCase;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class HiddenSharedRecipeExpiryScheduler {
	private final ExpireHiddenSharedRecipesUseCase expiry;
	private volatile boolean applicationReady;

	// ApplicationRunner의 기존 숨김 이력 검증이 실패하면 정리 작업도 시작하지 않는다.
	@EventListener(ApplicationReadyEvent.class)
	void ready() { applicationReady = true; }

	@Scheduled(fixedDelayString = "PT1M")
	void expire() {
		if (applicationReady) { expiry.expire(); }
	}
}
