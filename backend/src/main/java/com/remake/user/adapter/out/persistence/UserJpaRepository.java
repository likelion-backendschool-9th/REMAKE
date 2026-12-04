package com.remake.user.adapter.out.persistence;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.remake.user.domain.AuthProvider;

import jakarta.persistence.LockModeType;

interface UserJpaRepository extends JpaRepository<UserJpaEntity, Long> {

	Optional<UserJpaEntity> findByProviderAndProviderUserId(AuthProvider provider, String providerUserId);

	/** 회원 행을 잠그고 읽는다(SELECT ... FOR UPDATE 계열). 쓰기 트랜잭션 안에서만 쓴다 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select u from UserJpaEntity u where u.id = :id")
	Optional<UserJpaEntity> findByIdForUpdate(@Param("id") Long id);
}
