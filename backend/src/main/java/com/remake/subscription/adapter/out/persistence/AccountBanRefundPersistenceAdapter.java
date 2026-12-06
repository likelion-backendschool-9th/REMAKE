package com.remake.subscription.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.remake.subscription.application.port.out.AccountBanRefundPort;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
class AccountBanRefundPersistenceAdapter implements AccountBanRefundPort {

	private final JdbcClient jdbc;

	@Override
	public void enqueue(String orderId, Long userId, long amount, long subscribedDays, LocalDateTime now) {
		jdbc.sql("""
				INSERT INTO account_ban_refunds (order_id, user_id, amount, subscribed_days, created_at, next_attempt_at)
				VALUES (?, ?, ?, ?, ?, ?)
				ON CONFLICT (order_id) DO NOTHING
				""").params(orderId, userId, amount, subscribedDays, now, now).update();
	}

	@Override
	public Optional<Claim> claimNext(LocalDateTime now, LocalDateTime leaseUntil, UUID claimId) {
		// 선점만 커밋하고 나서 토스를 호출한다. 프로세스가 내려가면 leaseUntil에 다른 작업자가 이어받는다.
		return jdbc.sql("""
				UPDATE account_ban_refunds
				SET attempts = attempts + 1, claim_id = ?, next_attempt_at = ?
				WHERE order_id = (
				    SELECT order_id FROM account_ban_refunds
				    WHERE next_attempt_at <= ?
				    ORDER BY next_attempt_at, order_id LIMIT 1 FOR UPDATE SKIP LOCKED
				)
				RETURNING order_id, user_id, amount, subscribed_days, created_at, attempts
				""").params(claimId, leaseUntil, now)
				.query((rs, rowNum) -> new Claim(rs.getString("order_id"), rs.getLong("user_id"),
						rs.getLong("amount"), rs.getLong("subscribed_days"),
						rs.getObject("created_at", LocalDateTime.class), rs.getInt("attempts"), claimId))
				.optional();
	}

	@Override
	public boolean complete(Claim claim) {
		return jdbc.sql("DELETE FROM account_ban_refunds WHERE order_id = ? AND claim_id = ?")
				.params(claim.orderId(), claim.claimId()).update() == 1;
	}

	@Override
	public boolean reschedule(Claim claim, LocalDateTime nextAttemptAt) {
		return jdbc.sql("""
				UPDATE account_ban_refunds SET claim_id = NULL, next_attempt_at = ?
				WHERE order_id = ? AND claim_id = ?
				""").params(nextAttemptAt, claim.orderId(), claim.claimId()).update() == 1;
	}

	@Override
	public boolean requireManualReview(Claim claim) {
		return jdbc.sql("""
				UPDATE account_ban_refunds SET claim_id = NULL, next_attempt_at = NULL
				WHERE order_id = ? AND claim_id = ?
				""").params(claim.orderId(), claim.claimId()).update() == 1;
	}
}
