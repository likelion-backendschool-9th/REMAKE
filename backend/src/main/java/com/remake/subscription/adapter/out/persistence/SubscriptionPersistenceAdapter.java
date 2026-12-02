package com.remake.subscription.adapter.out.persistence;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.remake.subscription.application.port.out.DeleteSubscriptionPaymentsForUserPort;
import com.remake.subscription.application.port.out.LoadSubscriptionPaymentPort;
import com.remake.subscription.application.port.out.LoadSubscriptionPort;
import com.remake.subscription.application.port.out.SaveSubscriptionPaymentPort;
import com.remake.subscription.application.port.out.SaveSubscriptionPort;
import com.remake.subscription.application.port.out.SubscriptionStartLockPort;
import com.remake.subscription.domain.Subscription;
import com.remake.subscription.domain.SubscriptionPayment;
import com.remake.subscription.domain.SubscriptionPaymentStatus;
import com.remake.subscription.domain.SubscriptionStatus;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class SubscriptionPersistenceAdapter
		implements LoadSubscriptionPort, SaveSubscriptionPort, SaveSubscriptionPaymentPort,
		LoadSubscriptionPaymentPort, DeleteSubscriptionPaymentsForUserPort, SubscriptionStartLockPort {

	private static final EnumSet<SubscriptionStatus> UNFINISHED =
			EnumSet.of(SubscriptionStatus.ACTIVE, SubscriptionStatus.CANCELED);

	private final SubscriptionJpaRepository subscriptionRepository;
	private final SubscriptionPaymentJpaRepository paymentRepository;
	private final JdbcClient jdbc;

	/**
	 * PostgreSQL 트랜잭션 단위 advisory lock. 키는 "subscription_start:{userId}"의 64비트 해시라 다른 잠금과 섞이지 않는다.
	 * 행을 잠그지 않으므로 같은 회원의 다른 쓰기(프로필 수정, 재료 추가 등)는 막지 않는다.
	 */
	@Override
	public boolean tryLockStart(Long userId) {
		return Boolean.TRUE.equals(jdbc.sql("SELECT pg_try_advisory_xact_lock(hashtextextended(?, 0))")
				.param("subscription_start:" + userId)
				.query(Boolean.class)
				.single());
	}

	@Override
	public Optional<Subscription> findUnfinishedByUserId(Long userId) {
		return subscriptionRepository.findByUserIdAndStatusIn(userId, UNFINISHED).map(SubscriptionJpaEntity::toDomain);
	}

	@Override
	public Optional<Subscription> findByCustomerKey(String customerKey) {
		return subscriptionRepository.findByCustomerKey(customerKey).map(SubscriptionJpaEntity::toDomain);
	}

	@Override
	public List<Long> findDueSubscriptionIds(LocalDate billingDate) {
		return subscriptionRepository.findIdsByNextBillingDateLessThanEqualAndStatusIn(billingDate, UNFINISHED);
	}

	@Override
	public Optional<Subscription> findByIdForUpdate(Long subscriptionId) {
		return subscriptionRepository.findByIdForUpdate(subscriptionId).map(SubscriptionJpaEntity::toDomain);
	}

	@Override
	public Subscription save(Subscription subscription) {
		SubscriptionJpaEntity entity = subscription.id() == null
				? SubscriptionJpaEntity.from(subscription)
				: subscriptionRepository.findById(subscription.id()).map(existing -> {
					existing.apply(subscription);
					return existing;
				}).orElseGet(() -> SubscriptionJpaEntity.from(subscription));
		return subscriptionRepository.save(entity).toDomain();
	}

	@Override
	@Transactional
	public int endUnfinished(Long subscriptionId, LocalDateTime endedAt) {
		return subscriptionRepository.endUnfinished(subscriptionId, endedAt, UNFINISHED);
	}

	@Override
	public SubscriptionPayment save(SubscriptionPayment payment) {
		SubscriptionPaymentJpaEntity entity = payment.id() == null
				? SubscriptionPaymentJpaEntity.from(payment)
				: paymentRepository.findById(payment.id()).map(existing -> {
					existing.apply(payment);
					return existing;
				}).orElseGet(() -> SubscriptionPaymentJpaEntity.from(payment));
		return paymentRepository.save(entity).toDomain();
	}

	@Override
	public boolean existsByOrderId(String orderId) {
		return paymentRepository.existsByOrderId(orderId);
	}

	@Override
	public long countDoneBySubscriptionId(Long subscriptionId) {
		return paymentRepository.countBySubscriptionIdAndStatus(subscriptionId, SubscriptionPaymentStatus.DONE);
	}

	@Override
	public Optional<SubscriptionPayment> findLatestDoneBySubscriptionId(Long subscriptionId) {
		return paymentRepository
				.findFirstBySubscriptionIdAndStatusOrderByApprovedAtDescIdDesc(subscriptionId,
						SubscriptionPaymentStatus.DONE)
				.map(SubscriptionPaymentJpaEntity::toDomain);
	}

	@Override
	@Transactional
	public void deleteAllByUserId(Long userId) {
		paymentRepository.deleteAllByUserId(userId);
	}
}
