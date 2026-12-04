package com.remake.share.application.port.out;

import java.time.LocalDateTime;
import java.util.Optional;

import com.remake.share.domain.UserSanctionPolicy;

public interface LoadActiveUserSanctionPort {

	/** now 시점에 종료되지 않은(종료 시각이 now 뒤이거나 없는) 해당 종류의 제재가 있는지. */
	boolean existsActive(Long userId, UserSanctionPolicy.Type type, LocalDateTime now);

	/**
	 * 지금 유효한 {@code ACCOUNT_BAN}. 없으면 empty.
	 * 영구 정지는 {@link ActiveAccountBan#endsAt()}이 null이다. 계정 정지 캐시(#549)가 종료 시각을 본다.
	 */
	Optional<ActiveAccountBan> findActiveAccountBan(Long userId, LocalDateTime now);
}
