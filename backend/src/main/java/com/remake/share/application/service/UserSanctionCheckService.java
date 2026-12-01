package com.remake.share.application.service;

import java.time.Clock;
import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.share.application.port.in.CheckUserSanctionUseCase;
import com.remake.share.application.port.out.LoadActiveUserSanctionPort;
import com.remake.share.domain.UserSanctionPolicy;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class UserSanctionCheckService implements CheckUserSanctionUseCase {

	private final LoadActiveUserSanctionPort sanctions;
	private final Clock clock;

	@Override
	@Transactional(readOnly = true)
	public boolean isShareSuspended(Long userId) {
		return sanctions.existsActive(userId, UserSanctionPolicy.Type.SHARE_BAN, LocalDateTime.now(clock));
	}

	@Override
	@Transactional(readOnly = true)
	public boolean isAccountSuspended(Long userId) {
		return sanctions.existsActive(userId, UserSanctionPolicy.Type.ACCOUNT_BAN, LocalDateTime.now(clock));
	}
}
