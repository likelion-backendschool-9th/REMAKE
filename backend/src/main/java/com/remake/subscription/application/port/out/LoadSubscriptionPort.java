package com.remake.subscription.application.port.out;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import com.remake.subscription.domain.Subscription;

public interface LoadSubscriptionPort {

	Optional<Subscription> findUnfinishedByUserId(Long userId);

	Optional<Subscription> findByCustomerKey(String customerKey);

	List<Long> findDueSubscriptionIds(LocalDate billingDate);

	Optional<Subscription> findByIdForUpdate(Long subscriptionId);
}
