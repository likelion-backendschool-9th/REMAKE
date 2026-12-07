package com.remake.subscription.application.port.in;

/**
 * 계정 정지({@code ACCOUNT_BAN}) 적용 시 미종료 구독을 즉시 종료한다(#547).
 * 구독이 없으면 아무 것도 하지 않는다.
 */
public interface EndSubscriptionForAccountBanUseCase {

	void endForAccountBan(Long userId);
}
