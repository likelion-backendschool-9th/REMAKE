package com.remake.user.application.port.out;

import java.time.LocalDateTime;
import java.util.Optional;

import com.remake.user.domain.AccountDeletionRequest;

public interface LoadAccountDeletionRequestPort {

	/** 회원에게 아직 확인되지 않은 요청 중 가장 최근 것 */
	Optional<AccountDeletionRequest> findLatestOpenByUserId(Long userId);

	/** 회원의 인증번호 중 가장 최근에 5번 틀려 잠긴 시각(#442). 없으면 empty */
	Optional<LocalDateTime> findLatestLockedAt(Long userId);
}
