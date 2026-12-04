package com.remake.user.application.port.out;

import java.util.Optional;

import com.remake.user.domain.AuthProvider;
import com.remake.user.domain.User;

public interface LoadUserPort {

	Optional<User> findById(Long id);

	/**
	 * 회원 행을 잠그고 읽는다. 같은 회원의 동시 요청(온보딩 완료·계정 삭제)을 한 줄로 세운다(#192 AUTH-27·59).
	 * 트랜잭션 안에서만 부르고, 잠금은 그 트랜잭션이 끝날 때 풀린다.
	 */
	Optional<User> findByIdForUpdate(Long id);

	Optional<User> findByProviderAndProviderUserId(AuthProvider provider, String providerUserId);
}
