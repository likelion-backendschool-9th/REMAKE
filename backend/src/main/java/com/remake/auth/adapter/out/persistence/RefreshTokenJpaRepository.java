package com.remake.auth.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

interface RefreshTokenJpaRepository extends JpaRepository<RefreshTokenJpaEntity, Long> {

	Optional<RefreshTokenJpaEntity> findByTokenHash(String tokenHash);

	void deleteByTokenHash(String tokenHash);

	void deleteByUserId(Long userId);

	int deleteByExpiresAtLessThanEqual(LocalDateTime cutoff);
}
