package com.remake.share.application.port.out;

import java.time.LocalDateTime;

import com.remake.share.domain.UserSanctionPolicy;

public interface LoadActiveUserSanctionPort {

	/** now 시점에 종료되지 않은(종료 시각이 now 뒤이거나 없는) 해당 종류의 제재가 있는지. */
	boolean existsActive(Long userId, UserSanctionPolicy.Type type, LocalDateTime now);
}
