package com.remake.subscription.adapter.in.scheduler;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.remake.subscription.application.port.in.RunAccountBanRefundsUseCase;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class AccountBanRefundScheduler {

	private final RunAccountBanRefundsUseCase refunds;

	@Scheduled(fixedDelay = 60_000)
	void runRefunds() {
		refunds.runDueRefunds();
	}
}
