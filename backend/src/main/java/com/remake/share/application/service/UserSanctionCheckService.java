package com.remake.share.application.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.share.application.port.in.CheckUserSanctionUseCase;
import com.remake.share.application.port.out.ActiveAccountBan;
import com.remake.share.application.port.out.LoadActiveUserSanctionPort;
import com.remake.share.domain.UserSanctionPolicy;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class UserSanctionCheckService implements CheckUserSanctionUseCase {

	private final LoadActiveUserSanctionPort sanctions;
	private final AccountBanStatusCache accountBanCache;
	private final Clock clock;

	@Override
	@Transactional(readOnly = true)
	public boolean isShareSuspended(Long userId) {
		return sanctions.existsActive(userId, UserSanctionPolicy.Type.SHARE_BAN, LocalDateTime.now(clock));
	}

	@Override
	@Transactional(readOnly = true)
	public boolean isAccountSuspended(Long userId) {
		LocalDateTime now = LocalDateTime.now(clock);
		Instant instant = clock.instant();
		Optional<Boolean> cached = accountBanCache.get(userId, now, instant);
		if (cached.isPresent()) {
			return cached.get();
		}
		long generation = accountBanCache.generation(userId);
		Optional<ActiveAccountBan> ban = sanctions.findActiveAccountBan(userId, now);
		boolean suspended = ban.isPresent();
		LocalDateTime endsAt = ban.map(ActiveAccountBan::endsAt).orElse(null);
		accountBanCache.putIfGeneration(userId, generation, suspended, endsAt, instant);
		return suspended;
	}

	@Override
	public void evictAccountBanCache(Long userId) {
		accountBanCache.evict(userId);
	}
}
