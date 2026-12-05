package com.remake.subscription.application.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import com.remake.event.application.port.in.EventTrackCommand;
import com.remake.event.application.port.in.EventTracker;
import com.remake.event.domain.EventName;
import com.remake.event.domain.Screen;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.quota.application.port.in.GetPremiumBenefitUsageSinceUseCase;
import com.remake.subscription.application.port.in.CancelSubscriptionUseCase;
import com.remake.subscription.application.port.in.EndSubscriptionForAccountBanUseCase;
import com.remake.subscription.application.port.in.EndSubscriptionForWithdrawalUseCase;
import com.remake.subscription.application.port.in.GetSubscriptionUseCase;
import com.remake.subscription.application.port.in.PrepareBillingAuthUseCase;
import com.remake.subscription.application.port.in.RefundSubscriptionUseCase;
import com.remake.subscription.application.port.in.RunSubscriptionAutoPaymentUseCase;
import com.remake.subscription.application.port.in.StartSubscriptionUseCase;
import com.remake.subscription.application.port.out.BillingKeyCipherPort;
import com.remake.subscription.application.port.out.LoadSubscriptionPaymentPort;
import com.remake.subscription.application.port.out.LoadSubscriptionPort;
import com.remake.subscription.application.port.out.SaveSubscriptionPaymentPort;
import com.remake.subscription.application.port.out.SaveSubscriptionPort;
import com.remake.subscription.application.port.out.SubscriptionStartLockPort;
import com.remake.subscription.application.port.out.TossBillingPort;
import com.remake.subscription.domain.Subscription;
import com.remake.subscription.domain.SubscriptionPayment;
import com.remake.user.application.port.in.ChangeUserPlanUseCase;
import com.remake.user.application.port.in.GetUserUseCase;
import com.remake.user.domain.User;
import com.remake.user.domain.UserPlan;

import lombok.extern.slf4j.Slf4j;

/**
 * 구독 조회·카드 등록 준비·첫 결제·해지 예약(#167), 탈퇴 시 즉시 종료(#258), 7일 전액 환불(#343),
 * 계정 정지 시 즉시 종료(#547; 트랜잭션 안에서는 구독만 끊고, 7일·미사용 환불의 토스 취소·이벤트는 커밋 뒤).
 * 정기 자동결제 작업은 #168. 회원 조회·plan 변경은 user UseCase만 쓴다(#344).
 */
@Slf4j
@Service
public class SubscriptionService implements GetSubscriptionUseCase, PrepareBillingAuthUseCase, StartSubscriptionUseCase,
		CancelSubscriptionUseCase, EndSubscriptionForWithdrawalUseCase, EndSubscriptionForAccountBanUseCase,
		RefundSubscriptionUseCase, RunSubscriptionAutoPaymentUseCase {

	/** 결제일(승인일)부터 전액 환불 가능한 달력 일수(#228). 결제 당일 포함 7일. */
	static final int REFUND_WINDOW_DAYS = 7;
	static final String AUTO_PAYMENT_END_REASON = "canceled";
	/** 계정 정지({@code ACCOUNT_BAN})로 구독을 끊을 때 E88 {@code end_reason}(#547). */
	static final String ACCOUNT_BAN_END_REASON = "account_banned";

	private final GetUserUseCase getUserUseCase;
	private final ChangeUserPlanUseCase changeUserPlanUseCase;
	private final GetPremiumBenefitUsageSinceUseCase getPremiumBenefitUsageSinceUseCase;
	private final LoadSubscriptionPort loadSubscriptionPort;
	private final SaveSubscriptionPort saveSubscriptionPort;
	private final SaveSubscriptionPaymentPort saveSubscriptionPaymentPort;
	private final LoadSubscriptionPaymentPort loadSubscriptionPaymentPort;
	private final SubscriptionStartLockPort subscriptionStartLockPort;
	private final TossBillingPort tossBillingPort;
	private final BillingKeyCipherPort billingKeyCipherPort;
	private final EventTracker eventTracker;
	private final ApplicationEventPublisher eventPublisher;
	private final Clock clock;
	private final TransactionTemplate transactionTemplate;

	public SubscriptionService(GetUserUseCase getUserUseCase, ChangeUserPlanUseCase changeUserPlanUseCase,
			GetPremiumBenefitUsageSinceUseCase getPremiumBenefitUsageSinceUseCase,
			LoadSubscriptionPort loadSubscriptionPort, SaveSubscriptionPort saveSubscriptionPort,
			SaveSubscriptionPaymentPort saveSubscriptionPaymentPort,
			LoadSubscriptionPaymentPort loadSubscriptionPaymentPort, SubscriptionStartLockPort subscriptionStartLockPort,
			TossBillingPort tossBillingPort, BillingKeyCipherPort billingKeyCipherPort, EventTracker eventTracker,
			ApplicationEventPublisher eventPublisher, Clock clock, PlatformTransactionManager transactionManager) {
		this.getUserUseCase = getUserUseCase;
		this.changeUserPlanUseCase = changeUserPlanUseCase;
		this.getPremiumBenefitUsageSinceUseCase = getPremiumBenefitUsageSinceUseCase;
		this.loadSubscriptionPort = loadSubscriptionPort;
		this.saveSubscriptionPort = saveSubscriptionPort;
		this.saveSubscriptionPaymentPort = saveSubscriptionPaymentPort;
		this.loadSubscriptionPaymentPort = loadSubscriptionPaymentPort;
		this.subscriptionStartLockPort = subscriptionStartLockPort;
		this.tossBillingPort = tossBillingPort;
		this.billingKeyCipherPort = billingKeyCipherPort;
		this.eventTracker = eventTracker;
		this.eventPublisher = eventPublisher;
		this.clock = clock;
		this.transactionTemplate = new TransactionTemplate(transactionManager);
	}

	@Override
	@Transactional(readOnly = true)
	public SubscriptionView get(Long userId) {
		requireActiveUser(userId);
		return loadSubscriptionPort.findUnfinishedByUserId(userId)
				.map(this::toView)
				.orElseGet(this::noneView);
	}

	@Override
	@Transactional(readOnly = true)
	public BillingAuthView prepare(Long userId) {
		requireActiveUser(userId);
		rejectIfAlreadySubscribed(userId);
		return new BillingAuthView(UUID.randomUUID().toString(), Subscription.ORDER_NAME,
				Subscription.MONTHLY_PRICE_KRW);
	}

	/**
	 * 같은 회원의 시작 요청은 잠금으로 한 번에 하나만 처리한다(#423). 잠금은 확인·카드 키 발급·결제·저장을 감싸는
	 * 트랜잭션에 걸리고, 처리 중에 들어온 요청은 기다리지 않고 ALREADY_SUBSCRIBED(409)로 거절해 토스 결제를 한 번만 보낸다.
	 * 결제는 됐는데 저장이 실패(롤백)하면 그 결제를 바로 취소한다. 결제 실패 이벤트(E85)는 트랜잭션이 끝난 뒤 남긴다.
	 */
	@Override
	public SubscriptionView start(Command command) {
		AtomicReference<PaidStart> paid = new AtomicReference<>();
		StartResult result;
		try {
			result = transactionTemplate.execute(status -> startLocked(command, paid));
		} catch (RuntimeException ex) {
			PaidStart orphan = paid.get();
			if (orphan == null) {
				throw ex;
			}
			cancelOrphanStartPayment(command.userId(), orphan);
			if (ex instanceof DataIntegrityViolationException) {
				// 미종료 구독은 회원당 하나(uk_subscriptions_user_unfinished). 다른 경로로 먼저 생긴 경우다.
				throw new BusinessException(ErrorCode.ALREADY_SUBSCRIBED);
			}
			throw ex;
		}
		if (result.paymentFailure() != null) {
			trackPaymentFailed(command.userId(), result.paymentFailure().getErrorCode().name());
			throw result.paymentFailure();
		}
		return result.view();
	}

	private StartResult startLocked(Command command, AtomicReference<PaidStart> paid) {
		if (!subscriptionStartLockPort.tryLockStart(command.userId())) {
			throw new BusinessException(ErrorCode.ALREADY_SUBSCRIBED);
		}
		User user = requireActiveUser(command.userId());
		rejectIfAlreadySubscribed(user.id());
		if (!StringUtils.hasText(command.authKey()) || !StringUtils.hasText(command.customerKey())) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "카드 등록 결과를 확인해 주세요.");
		}
		loadSubscriptionPort.findByCustomerKey(command.customerKey()).ifPresent(existing -> {
			if (!existing.userId().equals(user.id())) {
				throw new BusinessException(ErrorCode.BILLING_AUTH_FAILED);
			}
			if (existing.isUnfinished()) {
				throw new BusinessException(ErrorCode.ALREADY_SUBSCRIBED);
			}
		});

		String plainBillingKey;
		try {
			plainBillingKey = tossBillingPort.issueBillingKey(command.authKey(), command.customerKey()).billingKey();
		} catch (BusinessException ex) {
			throw ex;
		} catch (RuntimeException ex) {
			throw new BusinessException(ErrorCode.BILLING_AUTH_FAILED);
		}
		if (!StringUtils.hasText(plainBillingKey)) {
			throw new BusinessException(ErrorCode.BILLING_AUTH_FAILED);
		}

		// 결제 전에 암호화한다. TOSS_BILLING_KEY_SECRET이 비면 charge 전에 실패해 과금만 되는 상태를 막는다.
		String encryptedKey = billingKeyCipherPort.encrypt(plainBillingKey);

		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();
		String orderId = "sub_" + UUID.randomUUID().toString().replace("-", "");
		TossBillingPort.ChargedPayment charged;
		try {
			charged = tossBillingPort.charge(plainBillingKey, command.customerKey(), orderId, Subscription.ORDER_NAME,
					Subscription.MONTHLY_PRICE_KRW);
		} catch (BusinessException ex) {
			// 아직 쓴 것이 없어 이 트랜잭션은 그대로 끝내고, 결제 실패 이벤트와 오류는 바깥에서 남긴다.
			return StartResult.failed(ex);
		} catch (RuntimeException ex) {
			return StartResult.failed(new BusinessException(ErrorCode.PAYMENT_UPSTREAM_ERROR));
		}
		paid.set(new PaidStart(orderId, charged));

		// 첫 결제 실패 시 구독 행을 만들지 않는다. subscription_payments.subscription_id가 NOT NULL이라
		// FAILED 결제 행은 남기지 않고 E85만 기록한다(errors.md의 FAILED 행 문구와 ERD 충돌).
		Subscription saved = saveSubscriptionPort.save(
				Subscription.start(user.id(), command.customerKey(), encryptedKey, today, now));
		LocalDate periodEnd = saved.nextBillingDate();
		saveSubscriptionPaymentPort.save(SubscriptionPayment.done(saved.id(), user.id(), orderId,
				charged.paymentKey(), Subscription.MONTHLY_PRICE_KRW, today, periodEnd, now));
		changeUserPlanUseCase.changePlan(user.id(), UserPlan.PREMIUM);
		eventTracker.track(EventName.SUBSCRIPTION_STARTED, Screen.SUBSCRIPTION_MANAGE,
				Map.of("payment_amount", Subscription.MONTHLY_PRICE_KRW),
				EventTrackCommand.ofUser(user.id()));
		return StartResult.started(toView(saved));
	}

	/** 결제는 승인됐는데 구독 저장이 롤백된 첫 결제를 취소한다. 취소도 실패하면 수동 환불할 수 있게 orderId를 남긴다. */
	private void cancelOrphanStartPayment(Long userId, PaidStart orphan) {
		try {
			tossBillingPort.cancelPayment(orphan.payment().paymentKey(), "구독 저장 실패로 첫 결제 취소",
					orphan.payment().amount());
			log.warn("구독 시작 저장 실패로 첫 결제 취소 userId={} orderId={}", userId, orphan.orderId());
		} catch (RuntimeException ex) {
			log.error("구독 시작 저장 실패 후 첫 결제 취소 실패. 수동 환불 필요 userId={} orderId={}", userId,
					orphan.orderId(), ex);
		}
	}

	/** 승인된 첫 결제. 저장이 롤백되면 취소할 대상이다. */
	private record PaidStart(String orderId, TossBillingPort.ChargedPayment payment) {
	}

	/** 시작 트랜잭션의 결과. 결제 실패는 트랜잭션을 끝낸 뒤 이벤트를 남기고 던진다. */
	private record StartResult(SubscriptionView view, BusinessException paymentFailure) {
		static StartResult started(SubscriptionView view) {
			return new StartResult(view, null);
		}

		static StartResult failed(BusinessException paymentFailure) {
			return new StartResult(null, paymentFailure);
		}
	}

	@Override
	@Transactional
	public SubscriptionView cancel(Long userId) {
		requireActiveUser(userId);
		Subscription subscription = loadSubscriptionPort.findUnfinishedByUserId(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.SUBSCRIPTION_NOT_FOUND));
		if (subscription.status() == com.remake.subscription.domain.SubscriptionStatus.CANCELED) {
			return toView(subscription);
		}
		LocalDateTime now = LocalDateTime.now(clock);
		Subscription canceled = saveSubscriptionPort.save(subscription.scheduleCancel(now));
		eventTracker.track(EventName.SUBSCRIPTION_CANCELED, Screen.SUBSCRIPTION_MANAGE,
				Map.of("subscribed_days", canceled.subscribedDays(now)),
				EventTrackCommand.ofUser(userId));
		return toView(canceled);
	}

	@Override
	@Transactional
	public void endForWithdrawal(Long userId) {
		LocalDateTime now = LocalDateTime.now(clock);
		loadSubscriptionPort.findUnfinishedByUserId(userId).ifPresent(subscription -> {
			int updated = saveSubscriptionPort.endUnfinished(subscription.id(), now);
			if (updated == 0) {
				return;
			}
			changeUserPlanUseCase.changePlan(userId, UserPlan.BASIC);
			eventTracker.track(EventName.SUBSCRIPTION_ENDED, Screen.SETTING_MAIN,
					Map.of("end_reason", "account_deleted", "subscribed_days", subscription.subscribedDays(now)),
					EventTrackCommand.ofUser(userId));
		});
	}

	@Override
	@Transactional
	public void endForAccountBan(Long userId) {
		LocalDateTime now = LocalDateTime.now(clock);
		loadSubscriptionPort.findUnfinishedByUserId(userId).ifPresent(subscription -> {
			// 트랜잭션 안: 구독만 끊고 환불 자격만 판정. 토스 취소·이벤트는 커밋 뒤(신고 처리 잠금·롤백과 어긋나지 않게).
			RefundEligibility eligibility = refundEligibility(subscription, now);
			int updated = saveSubscriptionPort.endUnfinished(subscription.id(), now);
			if (updated == 0) {
				return;
			}
			changeUserPlanUseCase.changePlan(userId, UserPlan.BASIC);
			eventPublisher.publishEvent(new AccountBanSubscriptionSettlementEvent(userId,
					subscription.subscribedDays(now),
					eligibility.ineligibleReason() == null ? eligibility.payment() : null));
		});
	}

	/**
	 * 계정 정지 구독 종료 커밋 뒤: 자격이 있으면 토스 취소 후 E89, 없거나 취소 실패면 E88 {@code account_banned}.
	 * 신고 처리 트랜잭션 밖에서 돌려 잠금을 쥔 채 외부 HTTP를 기다리지 않는다.
	 */
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
	void settleAccountBanSubscription(AccountBanSubscriptionSettlementEvent event) {
		if (event.payment() != null) {
			try {
				tossBillingPort.cancelPayment(event.payment().paymentKey(), "계정 정지 청약 철회 전액 환불",
						event.payment().amount());
				Map<String, Object> props = new LinkedHashMap<>();
				props.put("payment_amount", event.payment().amount());
				props.put("refund_amount", event.payment().amount());
				props.put("subscribed_days", event.subscribedDays());
				eventTracker.track(EventName.SUBSCRIPTION_REFUNDED, null, props,
						EventTrackCommand.ofUser(event.userId()));
				return;
			}
			catch (RuntimeException ex) {
				log.error("계정 정지 환불 토스 취소 실패. E88 account_banned·수동 환불 필요 userId={} paymentKey={}",
						event.userId(), event.payment().paymentKey(), ex);
			}
		}
		eventTracker.track(EventName.SUBSCRIPTION_ENDED, null,
				Map.of("end_reason", ACCOUNT_BAN_END_REASON, "subscribed_days", event.subscribedDays()),
				EventTrackCommand.ofUser(event.userId()));
	}

	@Override
	public SubscriptionView refund(Long userId) {
		requireActiveUser(userId);
		Subscription subscription = loadSubscriptionPort.findUnfinishedByUserId(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.SUBSCRIPTION_NOT_FOUND));
		RefundEligibility eligibility = refundEligibility(subscription, LocalDateTime.now(clock));
		if (eligibility.ineligibleReason() != null) {
			throw new BusinessException(ErrorCode.REFUND_NOT_ELIGIBLE, ErrorCode.REFUND_NOT_ELIGIBLE.getMessage(),
					Map.of("reason", eligibility.ineligibleReason()));
		}

		long refundAmount = eligibility.payment().amount();
		try {
			tossBillingPort.cancelPayment(eligibility.payment().paymentKey(), "청약 철회 전액 환불", refundAmount);
		} catch (BusinessException ex) {
			throw ex;
		} catch (RuntimeException ex) {
			throw new BusinessException(ErrorCode.PAYMENT_UPSTREAM_ERROR);
		}

		LocalDateTime now = LocalDateTime.now(clock);
		return transactionTemplate.execute(status -> {
			if (!endAfterFullRefund(subscription, eligibility.payment(), now)) {
				throw new BusinessException(ErrorCode.SUBSCRIPTION_NOT_FOUND);
			}
			return noneView();
		});
	}

	/** 전액 환불 성공 후 구독 ENDED·BASIC·E89. 이미 끝난 구독이면 false. */
	private boolean endAfterFullRefund(Subscription subscription, SubscriptionPayment payment, LocalDateTime now) {
		int updated = saveSubscriptionPort.endUnfinished(subscription.id(), now);
		if (updated == 0) {
			return false;
		}
		changeUserPlanUseCase.changePlan(subscription.userId(), UserPlan.BASIC);
		Map<String, Object> props = new LinkedHashMap<>();
		props.put("payment_amount", payment.amount());
		props.put("refund_amount", payment.amount());
		props.put("subscribed_days", subscription.subscribedDays(now));
		eventTracker.track(EventName.SUBSCRIPTION_REFUNDED, null, props,
				EventTrackCommand.ofUser(subscription.userId()));
		return true;
	}

	/** 계정 정지 구독 종료 커밋 뒤 토스 취소·이벤트용. {@code payment}가 있으면 환불 시도. */
	record AccountBanSubscriptionSettlementEvent(Long userId, long subscribedDays, SubscriptionPayment payment) {
	}

	/**
	 * 앱 환불과 같은 7일·혜택 미사용 조건. 불가면 {@code ineligibleReason}에
	 * {@code NO_PAYMENT}/{@code WINDOW_EXPIRED}/{@code BENEFIT_USED}.
	 */
	private RefundEligibility refundEligibility(Subscription subscription, LocalDateTime now) {
		SubscriptionPayment payment = loadSubscriptionPaymentPort.findLatestDoneBySubscriptionId(subscription.id())
				.orElse(null);
		if (payment == null || !StringUtils.hasText(payment.paymentKey())) {
			return RefundEligibility.ineligible("NO_PAYMENT");
		}
		// 혜택 미사용은 "결제 시각 이후"만 센다(#228). 결제 당일 자정부터가 아니다.
		LocalDateTime paidAt = payment.approvedAt() != null ? payment.approvedAt() : payment.createdAt();
		if (paidAt == null || ChronoUnit.DAYS.between(paidAt.toLocalDate(), now.toLocalDate()) >= REFUND_WINDOW_DAYS) {
			return RefundEligibility.ineligible("WINDOW_EXPIRED");
		}
		if (!getPremiumBenefitUsageSinceUseCase.since(subscription.userId(), paidAt).unused()) {
			return RefundEligibility.ineligible("BENEFIT_USED");
		}
		return RefundEligibility.eligible(payment);
	}

	private record RefundEligibility(SubscriptionPayment payment, String ineligibleReason) {
		static RefundEligibility eligible(SubscriptionPayment payment) {
			return new RefundEligibility(payment, null);
		}

		static RefundEligibility ineligible(String reason) {
			return new RefundEligibility(null, reason);
		}
	}

	@Override
	public int runDueSubscriptions() {
		LocalDate today = LocalDate.now(clock);
		int processed = 0;
		for (Long subscriptionId : loadSubscriptionPort.findDueSubscriptionIds(today)) {
			try {
				if (processDueSubscription(subscriptionId, today)) {
					processed++;
				}
			} catch (RuntimeException ex) {
				// 한 구독의 저장·plan 변경 예외가 나머지 청구를 막지 않게 한다(#377 리뷰).
				log.error("구독 자동 결제 처리 중 예외 subscriptionId={}", subscriptionId, ex);
			}
		}
		return processed;
	}

	/**
	 * 잠금·대상 확인은 짧은 트랜잭션, 토스 청구는 트랜잭션 밖(start와 동일).
	 * next_billing_date &lt;= 오늘인 놓친 청구일도 처리한다. 한 실행에서는 구독당 한 주기만 청구하고,
	 * 남은 도래분은 다음 배치에서 처리한다(이중 청구 완화).
	 */
	private boolean processDueSubscription(Long subscriptionId, LocalDate today) {
		Optional<DueWork> work = prepareDueWork(subscriptionId, today);
		if (work.isEmpty()) {
			return false;
		}
		DueWork due = work.get();
		if (due.endCanceled()) {
			return true;
		}
		chargeAndPersistRenewal(due);
		return true;
	}

	private Optional<DueWork> prepareDueWork(Long subscriptionId, LocalDate today) {
		return transactionTemplate.execute(status -> {
			Subscription subscription = loadSubscriptionPort.findByIdForUpdate(subscriptionId).orElse(null);
			if (subscription == null || !subscription.isUnfinished()
					|| subscription.nextBillingDate().isAfter(today)) {
				return Optional.empty();
			}
			LocalDateTime now = LocalDateTime.now(clock);
			if (subscription.status() == com.remake.subscription.domain.SubscriptionStatus.CANCELED) {
				endSubscription(subscription, now, AUTO_PAYMENT_END_REASON);
				return Optional.of(DueWork.canceledEnded());
			}
			LocalDate dueDate = subscription.nextBillingDate();
			String orderId = renewalOrderId(subscription.id(), dueDate);
			if (saveSubscriptionPaymentPort.existsByOrderId(orderId)) {
				return Optional.empty();
			}
			return Optional.of(DueWork.renewal(subscription, dueDate, orderId));
		});
	}

	private void chargeAndPersistRenewal(DueWork due) {
		TossBillingPort.ChargedPayment charged;
		try {
			charged = chargeRenewal(due);
		} catch (BusinessException ex) {
			// 확정 실패(PAYMENT_FAILED)만 종료. 조회·업스트림 불확실은 바깥으로 올려 구독을 유지한다.
			if (ex.getErrorCode() != ErrorCode.PAYMENT_FAILED) {
				throw ex;
			}
			LocalDateTime now = LocalDateTime.now(clock);
			transactionTemplate.executeWithoutResult(
					status -> recordRenewalFailure(due.subscription().id(), due.orderId(), due.dueDate(), now,
							ex.getErrorCode().name()));
			return;
		}

		TossBillingPort.ChargedPayment paid = charged;
		Boolean shouldCancelOrphan = transactionTemplate.execute(status -> {
			Subscription locked = loadSubscriptionPort.findByIdForUpdate(due.subscription().id()).orElse(null);
			if (locked == null
					|| locked.status() != com.remake.subscription.domain.SubscriptionStatus.ACTIVE
					|| !due.dueDate().equals(locked.nextBillingDate())) {
				return true;
			}
			if (saveSubscriptionPaymentPort.existsByOrderId(due.orderId())) {
				return false;
			}
			LocalDateTime now = LocalDateTime.now(clock);
			Subscription renewed = saveSubscriptionPort.save(locked.renew(due.dueDate()));
			saveSubscriptionPaymentPort.save(SubscriptionPayment.done(renewed.id(), renewed.userId(), due.orderId(),
					paid.paymentKey(), renewed.price(), due.dueDate(), renewed.nextBillingDate(), now));
			changeUserPlanUseCase.changePlan(renewed.userId(), UserPlan.PREMIUM);
			long renewalCount = Math.max(1L, saveSubscriptionPaymentPort.countDoneBySubscriptionId(renewed.id()) - 1L);
			eventTracker.track(EventName.SUBSCRIPTION_RENEWED, null,
					Map.of("payment_amount", renewed.price(), "renewal_count", renewalCount),
					EventTrackCommand.ofUser(renewed.userId()));
			return false;
		});
		if (!Boolean.TRUE.equals(shouldCancelOrphan)) {
			return;
		}
		// 승인 직후 CANCELED/ENDED·청구일 불일치면 고아 결제를 취소한다.
		try {
			tossBillingPort.cancelPayment(paid.paymentKey(), "구독 상태 불일치로 자동결제 취소", paid.amount());
			log.warn("자동결제 승인 후 구독 상태 불일치로 취소 orderId={}", due.orderId());
		} catch (RuntimeException ex) {
			log.error("자동결제 승인 후 취소 실패 orderId={}", due.orderId(), ex);
		}
	}

	/**
	 * decrypt 실패·조회 업스트림 실패는 BusinessException(PAYMENT_FAILED)이 아니므로 구독을 종료하지 않는다.
	 * 청구 4xx(PAYMENT_FAILED) 또는 조회 404(주문 없음)로만 실패를 확정한다.
	 */
	private TossBillingPort.ChargedPayment chargeRenewal(DueWork due) {
		String billingKey = billingKeyCipherPort.decrypt(due.subscription().billingKeyEncrypted());
		try {
			return tossBillingPort.charge(billingKey, due.subscription().customerKey(), due.orderId(),
					Subscription.ORDER_NAME, due.subscription().price());
		} catch (RuntimeException chargeEx) {
			Optional<TossBillingPort.ChargedPayment> paid;
			try {
				paid = tossBillingPort.findPaidByOrderId(due.orderId());
			} catch (BusinessException lookupEx) {
				throw lookupEx;
			} catch (RuntimeException lookupEx) {
				throw lookupEx;
			}
			if (paid.isPresent()) {
				return paid.get();
			}
			if (chargeEx instanceof BusinessException businessException
					&& businessException.getErrorCode() == ErrorCode.PAYMENT_FAILED) {
				throw businessException;
			}
			// 타임아웃·5xx 뒤 주문 없음(404)이 확인되면 실패로 확정한다.
			throw new BusinessException(ErrorCode.PAYMENT_FAILED);
		}
	}

	private void recordRenewalFailure(Long subscriptionId, String orderId, LocalDate dueDate, LocalDateTime now,
			String errorCode) {
		Subscription locked = loadSubscriptionPort.findByIdForUpdate(subscriptionId).orElse(null);
		if (locked == null || !locked.isUnfinished()) {
			return;
		}
		if (!saveSubscriptionPaymentPort.existsByOrderId(orderId)) {
			LocalDate periodEnd = locked.nextRenewalBillingDate(dueDate);
			saveSubscriptionPaymentPort.save(SubscriptionPayment.failed(locked.id(), locked.userId(), orderId,
					locked.price(), errorCode, dueDate, periodEnd, now));
		}
		endSubscription(locked, now, AUTO_PAYMENT_END_REASON);
		eventTracker.track(EventName.SUBSCRIPTION_PAYMENT_FAILED, null,
				Map.of("is_renewal", true, "error_code", errorCode),
				EventTrackCommand.ofUser(locked.userId()));
	}

	private void endSubscription(Subscription subscription, LocalDateTime now, String endReason) {
		int updated = saveSubscriptionPort.endUnfinished(subscription.id(), now);
		if (updated == 0) {
			return;
		}
		changeUserPlanUseCase.changePlan(subscription.userId(), UserPlan.BASIC);
		eventTracker.track(EventName.SUBSCRIPTION_ENDED, null,
				Map.of("end_reason", endReason, "subscribed_days", subscription.subscribedDays(now)),
				EventTrackCommand.ofUser(subscription.userId()));
	}

	private static String renewalOrderId(Long subscriptionId, LocalDate billingDate) {
		return "sub_renew_" + subscriptionId + "_" + billingDate.toString().replace("-", "");
	}

	private record DueWork(Subscription subscription, LocalDate dueDate, String orderId, boolean endCanceled) {
		static DueWork canceledEnded() {
			return new DueWork(null, null, null, true);
		}

		static DueWork renewal(Subscription subscription, LocalDate dueDate, String orderId) {
			return new DueWork(subscription, dueDate, orderId, false);
		}
	}

	private void trackPaymentFailed(Long userId, String errorCode) {
		eventTracker.track(EventName.SUBSCRIPTION_PAYMENT_FAILED, Screen.SUBSCRIPTION_MANAGE,
				Map.of("is_renewal", false, "error_code", errorCode),
				EventTrackCommand.ofUser(userId));
	}

	private void rejectIfAlreadySubscribed(Long userId) {
		if (loadSubscriptionPort.findUnfinishedByUserId(userId).isPresent()) {
			throw new BusinessException(ErrorCode.ALREADY_SUBSCRIBED);
		}
	}

	private User requireActiveUser(Long userId) {
		User user = getUserUseCase.getUser(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
		if (!user.isActive()) {
			throw new BusinessException(ErrorCode.UNAUTHORIZED);
		}
		return user;
	}

	private SubscriptionView noneView() {
		LocalDate next = Subscription.nextBillingDate(LocalDate.now(clock));
		return new SubscriptionView(SubscriptionViewStatus.NONE, Subscription.MONTHLY_PRICE_KRW, next, null);
	}

	private SubscriptionView toView(Subscription subscription) {
		SubscriptionViewStatus status = SubscriptionViewStatus.from(subscription.status());
		LocalDate periodEnd = status == SubscriptionViewStatus.CANCELED
				? subscription.nextBillingDate().minusDays(1)
				: null;
		return new SubscriptionView(status, subscription.price(), subscription.nextBillingDate(), periodEnd);
	}
}
