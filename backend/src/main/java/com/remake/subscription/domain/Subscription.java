package com.remake.subscription.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;

/**
 * 프리미엄 구독(토스 카드 자동결제). 미종료(ACTIVE|CANCELED)는 회원당 하나.
 */
public record Subscription(
		Long id,
		Long userId,
		SubscriptionStatus status,
		String customerKey,
		String billingKeyEncrypted,
		long price,
		LocalDate currentPeriodStart,
		LocalDate nextBillingDate,
		LocalDateTime canceledAt,
		LocalDateTime endedAt,
		LocalDateTime createdAt) {

	public static final long MONTHLY_PRICE_KRW = 9900L;
	public static final String ORDER_NAME = "REMAKE 프리미엄 구독";

	public static Subscription start(Long userId, String customerKey, String billingKeyEncrypted,
			LocalDate periodStart, LocalDateTime createdAt) {
		if (userId == null) {
			throw new IllegalArgumentException("userId가 필요합니다.");
		}
		if (customerKey == null || customerKey.isBlank()) {
			throw new IllegalArgumentException("customerKey가 필요합니다.");
		}
		if (billingKeyEncrypted == null || billingKeyEncrypted.isBlank()) {
			throw new IllegalArgumentException("billingKey가 필요합니다.");
		}
		if (periodStart == null || createdAt == null) {
			throw new IllegalArgumentException("기간·생성 시각이 필요합니다.");
		}
		return new Subscription(null, userId, SubscriptionStatus.ACTIVE, customerKey, billingKeyEncrypted,
				MONTHLY_PRICE_KRW, periodStart, nextBillingDate(periodStart), null, null, createdAt);
	}

	public static Subscription restore(Long id, Long userId, SubscriptionStatus status, String customerKey,
			String billingKeyEncrypted, long price, LocalDate currentPeriodStart, LocalDate nextBillingDate,
			LocalDateTime canceledAt, LocalDateTime endedAt, LocalDateTime createdAt) {
		return new Subscription(id, userId, status, customerKey, billingKeyEncrypted, price, currentPeriodStart,
				nextBillingDate, canceledAt, endedAt, createdAt);
	}

	/**
	 * 기준일 + 1개월. 청구일은 {@code billingDayOfMonth}를 유지하고, 그 달에 해당 일이 없으면 말일.
	 * 자동 연장은 가입일(생성일)의 일을 앵커로 써서 1/31 → 2/28 → 3/31처럼 말일 드리프트를 막는다.
	 */
	public static LocalDate nextBillingDate(LocalDate from, int billingDayOfMonth) {
		if (from == null) {
			throw new IllegalArgumentException("기준일이 필요합니다.");
		}
		if (billingDayOfMonth < 1 || billingDayOfMonth > 31) {
			throw new IllegalArgumentException("청구일이 올바르지 않습니다.");
		}
		YearMonth target = YearMonth.from(from).plusMonths(1);
		int day = Math.min(billingDayOfMonth, target.lengthOfMonth());
		return target.atDay(day);
	}

	/** 첫 기간용. 시작일의 일을 청구일 앵커로 쓴다. */
	public static LocalDate nextBillingDate(LocalDate start) {
		return nextBillingDate(start, start.getDayOfMonth());
	}

	/** 자동 연장 시 다음 결제일. 생성일(가입일)의 일을 앵커로 유지한다. */
	public LocalDate nextRenewalBillingDate(LocalDate periodStart) {
		return nextBillingDate(periodStart, createdAt.toLocalDate().getDayOfMonth());
	}

	public boolean isUnfinished() {
		return status.isUnfinished();
	}

	public Subscription scheduleCancel(LocalDateTime canceledAt) {
		if (!isUnfinished()) {
			throw new IllegalStateException("종료된 구독은 해지할 수 없습니다.");
		}
		if (status == SubscriptionStatus.CANCELED) {
			return this;
		}
		if (canceledAt == null) {
			throw new IllegalArgumentException("해지 시각이 필요합니다.");
		}
		return new Subscription(id, userId, SubscriptionStatus.CANCELED, customerKey, billingKeyEncrypted, price,
				currentPeriodStart, nextBillingDate, canceledAt, endedAt, createdAt);
	}

	public Subscription renew(LocalDate periodStart) {
		if (status != SubscriptionStatus.ACTIVE) {
			throw new IllegalStateException("ACTIVE 구독만 자동 연장할 수 있습니다.");
		}
		if (periodStart == null) {
			throw new IllegalArgumentException("다음 기간 시작일이 필요합니다.");
		}
		return new Subscription(id, userId, SubscriptionStatus.ACTIVE, customerKey, billingKeyEncrypted, price,
				periodStart, nextRenewalBillingDate(periodStart), canceledAt, endedAt, createdAt);
	}

	public Subscription end(LocalDateTime endedAt) {
		if (status == SubscriptionStatus.ENDED) {
			return this;
		}
		if (endedAt == null) {
			throw new IllegalArgumentException("종료 시각이 필요합니다.");
		}
		return new Subscription(id, userId, SubscriptionStatus.ENDED, customerKey, null, price, currentPeriodStart,
				nextBillingDate, canceledAt, endedAt, createdAt);
	}

	public Subscription withId(Long id) {
		return new Subscription(id, userId, status, customerKey, billingKeyEncrypted, price, currentPeriodStart,
				nextBillingDate, canceledAt, endedAt, createdAt);
	}

	public long subscribedDays(LocalDateTime at) {
		if (createdAt == null || at == null) {
			return 0L;
		}
		long days = java.time.temporal.ChronoUnit.DAYS.between(createdAt.toLocalDate(), at.toLocalDate());
		return Math.max(0L, days);
	}
}
