package com.remake.subscription.application.port.out;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

public interface AccountBanRefundPort {

	void enqueue(String orderId, Long userId, long amount, long subscribedDays, LocalDateTime now);

	Optional<Claim> claimNext(LocalDateTime now, LocalDateTime leaseUntil, UUID claimId);

	boolean complete(Claim claim);

	boolean reschedule(Claim claim, LocalDateTime nextAttemptAt);

	boolean requireManualReview(Claim claim);

	record Claim(String orderId, Long userId, long amount, long subscribedDays, LocalDateTime createdAt,
			int attempts, UUID claimId) {
	}
}
