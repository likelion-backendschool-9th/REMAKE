package com.remake.quota.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.remake.quota.application.port.out.GenerationQuotaAdjustmentPort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class GenerationQuotaAdjustmentPersistenceAdapter implements GenerationQuotaAdjustmentPort {
	private final NamedParameterJdbcTemplate jdbc;

	@Override
	public boolean userExists(Long userId) {
		Integer count = jdbc.queryForObject("SELECT count(*) FROM users WHERE id = :user",
				new MapSqlParameterSource("user", userId), Integer.class);
		return count != null && count > 0;
	}

	@Override
	public boolean isWithdrawn(Long userId) {
		Integer count = jdbc.queryForObject(
				"SELECT count(*) FROM users WHERE id = :user AND deleted_at IS NOT NULL",
				new MapSqlParameterSource("user", userId), Integer.class);
		return count != null && count > 0;
	}

	@Override
	public void addAdjustment(Long userId, Long adminId, int amount, String reason, LocalDateTime now,
			LocalDateTime expiresAt) {
		jdbc.update("""
				INSERT INTO generation_quota_grants
					(user_id, shared_recipe_id, week_start, rank_no, grant_type, reason, admin_id,
					 amount, remaining, expires_at, created_at)
				VALUES (:user, NULL, NULL, NULL, 'ADMIN_ADJUST', :reason, :admin,
					 :amount, :remaining, :expiry, :now)
				""", new MapSqlParameterSource()
					.addValue("user", userId).addValue("reason", reason).addValue("admin", adminId)
					.addValue("amount", amount).addValue("remaining", Math.max(amount, 0))
					.addValue("expiry", expiresAt).addValue("now", now));
	}

	@Override
	public void deductNearestExpiry(Long userId, int count, LocalDateTime now) {
		List<Grant> grants = jdbc.query("""
				SELECT id, remaining FROM generation_quota_grants
				WHERE user_id = :user AND remaining > 0 AND created_at <= :now AND expires_at > :now
				ORDER BY expires_at, id FOR UPDATE
				""", new MapSqlParameterSource("user", userId).addValue("now", now),
				(rs, n) -> new Grant(rs.getLong("id"), rs.getInt("remaining")));
		int need = count;
		for (Grant grant : grants) {
			if (need == 0) {
				break;
			}
			int take = Math.min(grant.remaining(), need);
			jdbc.update("UPDATE generation_quota_grants SET remaining = remaining - :take WHERE id = :id",
					new MapSqlParameterSource("take", take).addValue("id", grant.id()));
			need -= take;
		}
	}

	private record Grant(long id, int remaining) { }
}
