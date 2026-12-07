package com.remake.subscription.application.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.remake.event.application.port.in.EventTrackCommand;
import com.remake.event.application.port.in.EventTracker;
import com.remake.event.domain.EventName;
import com.remake.subscription.application.port.in.RunAccountBanRefundsUseCase;
import com.remake.subscription.application.port.out.AccountBanRefundPort;
import com.remake.subscription.application.port.out.AccountBanRefundPort.Claim;
import com.remake.subscription.application.port.out.TossBillingPort;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
class AccountBanRefundService implements RunAccountBanRefundsUseCase {

	private static final int MAX_REFUNDS_PER_RUN = 10;
	private static final int MAX_ATTEMPTS = 5;
	private static final int IDEMPOTENCY_RETRY_DAYS = 14;

	private final AccountBanRefundPort refunds;
	private final TossBillingPort toss;
	private final EventTracker events;
	private final Clock clock;
	private final TransactionTemplate transactions;

	AccountBanRefundService(AccountBanRefundPort refunds, TossBillingPort toss, EventTracker events,
			Clock clock, PlatformTransactionManager transactionManager) {
		this.refunds = refunds;
		this.toss = toss;
		this.events = events;
		this.clock = clock;
		this.transactions = new TransactionTemplate(transactionManager);
	}

	@Override
	public void runDueRefunds() {
		for (int processed = 0; processed < MAX_REFUNDS_PER_RUN; processed++) {
			LocalDateTime now = LocalDateTime.now(clock);
			Optional<Claim> claim = refunds.claimNext(now, now.plusMinutes(2), UUID.randomUUID());
			if (claim.isEmpty()) {
				return;
			}
			settle(claim.get());
		}
	}

	private void settle(Claim claim) {
		// 토스 멱등키 유효 기간(15일)이 지난 요청은 다시 취소하지 않는다. 완료 여부 조회는 기간과 무관하다.
		boolean withinRetryWindow = LocalDateTime.now(clock).isBefore(claim.createdAt().plusDays(IDEMPOTENCY_RETRY_DAYS));
		try {
			Optional<String> paymentKey = toss.findPaymentKeyForFullCancellation(claim.orderId(), claim.amount());
			if (paymentKey.isPresent()) {
				if (!withinRetryWindow || claim.attempts() > MAX_ATTEMPTS) {
					requireManualReview(claim);
					return;
				}
				toss.cancelPayment(paymentKey.get(), "계정 정지 청약 철회 전액 환불", claim.amount(),
						"account-ban-refund-" + claim.orderId());
			}
		} catch (RuntimeException ex) {
			if (withinRetryWindow && claim.attempts() <= MAX_ATTEMPTS) {
				// 마지막 취소가 응답 없이 끝나도 다음 시도에서 조회로 최종 결과를 확인한다.
				refunds.reschedule(claim, LocalDateTime.now(clock).plusMinutes(5));
				log.warn("계정 정지 환불 재확인 예정 orderId={} attempt={}", claim.orderId(), claim.attempts());
			} else {
				requireManualReview(claim);
			}
			return;
		}
		transactions.executeWithoutResult(status -> {
			if (refunds.complete(claim)) {
				events.track(EventName.SUBSCRIPTION_REFUNDED, null, Map.of(
						"payment_amount", claim.amount(),
						"refund_amount", claim.amount(),
						"subscribed_days", claim.subscribedDays()), EventTrackCommand.ofUser(claim.userId()));
			}
		});
	}

	private void requireManualReview(Claim claim) {
		if (refunds.requireManualReview(claim)) {
			log.error("계정 정지 환불 토스 상태 대사 필요 orderId={} attempts={}", claim.orderId(), claim.attempts());
		}
	}
}
