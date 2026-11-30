package com.remake.subscription.adapter.in.scheduler;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.remake.subscription.application.port.in.RunSubscriptionAutoPaymentUseCase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 매일 새벽(한국 시간) 정기 결제와 해지 예정 구독 종료를 처리한다. */
@Slf4j
@Component
@RequiredArgsConstructor
class SubscriptionAutoPaymentScheduler {

	private final RunSubscriptionAutoPaymentUseCase runSubscriptionAutoPaymentUseCase;

	@Scheduled(cron = "0 10 3 * * *", zone = "Asia/Seoul")
	void runAutoPayment() {
		int processed = runSubscriptionAutoPaymentUseCase.runDueSubscriptions();
		log.info("구독 자동 결제 작업 완료 processed={}", processed);
	}
}
