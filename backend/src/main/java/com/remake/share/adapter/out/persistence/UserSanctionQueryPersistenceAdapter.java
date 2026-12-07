package com.remake.share.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.remake.share.application.port.out.ActiveAccountBan;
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

	@Override
	public Optional<ActiveAccountBan> findActiveAccountBan(Long userId, LocalDateTime now) {
		List<LocalDateTime> endsAt = jdbc.sql("""
				SELECT ends_at FROM user_sanctions
				WHERE user_id = :userId AND type = :type AND (ends_at IS NULL OR ends_at > :now)
				ORDER BY CASE WHEN ends_at IS NULL THEN 0 ELSE 1 END, ends_at DESC
				LIMIT 1
				""").param("userId", userId)
				.param("type", UserSanctionPolicy.Type.ACCOUNT_BAN.name())
				.param("now", now)
				.query((rs, rowNum) -> rs.getObject("ends_at", LocalDateTime.class))
				.list();
		if (endsAt.isEmpty()) {
			return Optional.empty();
		}
		return Optional.of(new ActiveAccountBan(endsAt.getFirst()));
	}
}
