package com.remake.subscription.application.port.in;

/** 매일 새벽 구독 자동 결제와 해지 종료를 수행한다. */
public interface RunSubscriptionAutoPaymentUseCase {

	int runDueSubscriptions();
}
