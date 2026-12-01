package com.remake.share.adapter.out.persistence;

import java.time.LocalDateTime;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.remake.share.application.port.out.LoadActiveUserSanctionPort;
import com.remake.share.domain.UserSanctionPolicy;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
class UserSanctionQueryPersistenceAdapter implements LoadActiveUserSanctionPort {

	private final JdbcClient jdbc;

	@Override
	public boolean existsActive(Long userId, UserSanctionPolicy.Type type, LocalDateTime now) {
		return jdbc.sql("""
				SELECT EXISTS (
					SELECT 1 FROM user_sanctions
					WHERE user_id = :userId AND type = :type AND (ends_at IS NULL OR ends_at > :now)
				)
				""").param("userId", userId).param("type", type.name()).param("now", now)
				.query(Boolean.class).single();
	}
}
