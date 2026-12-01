package com.remake.user.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.remake.user.application.port.out.LoadAdminUserPort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class AdminUserPersistenceAdapter implements LoadAdminUserPort {

	// 지금 유효한 제재 = 종료 시각이 없거나 아직 지나지 않은 제재
	private static final String ACTIVE_SANCTION = "(s.ends_at IS NULL OR s.ends_at > :now)";

	private final NamedParameterJdbcTemplate jdbc;

	@Override
	public List<AdminUserRow> findUsers(boolean sanctionedOnly, Long userId, LocalDateTime now, int limit,
			long offset) {
		var params = params(now).addValue("limit", limit).addValue("offset", offset);
		String sql = """
				SELECT u.id, u.provider, u.plan, u.created_at, u.deleted_at,
				       (SELECT count(*) FROM user_sanctions v WHERE v.user_id = u.id) AS violation_count,
				       cur.level, cur.type, cur.ends_at
				FROM users u
				LEFT JOIN LATERAL (
				    SELECT s.level, s.type, s.ends_at FROM user_sanctions s
				    WHERE s.user_id = u.id AND %s
				    ORDER BY s.level DESC LIMIT 1
				) cur ON true
				WHERE 1 = 1%s%s
				ORDER BY u.id DESC
				LIMIT :limit OFFSET :offset
				""".formatted(ACTIVE_SANCTION, userFilter(userId, params), sanctionedOnly ? " AND cur.level IS NOT NULL" : "");
		return jdbc.query(sql, params, (rs, n) -> new AdminUserRow(rs.getLong("id"), rs.getString("provider"),
				rs.getString("plan"), rs.getTimestamp("created_at").toLocalDateTime(), dateTime(rs, "deleted_at"),
				rs.getLong("violation_count"), rs.getObject("level") == null ? null : rs.getInt("level"),
				rs.getString("type"), dateTime(rs, "ends_at")));
	}

	@Override
	public long countUsers(boolean sanctionedOnly, Long userId, LocalDateTime now) {
		var params = params(now);
		String sql = """
				SELECT count(*) FROM users u
				WHERE 1 = 1%s%s
				""".formatted(userFilter(userId, params), sanctionedOnly
				? " AND EXISTS (SELECT 1 FROM user_sanctions s WHERE s.user_id = u.id AND " + ACTIVE_SANCTION + ")" : "");
		Long count = jdbc.queryForObject(sql, params, Long.class);
		return count == null ? 0 : count;
	}

	@Override
	public Optional<AdminUserBase> findUser(Long userId) {
		return jdbc.query("SELECT id, provider, created_at, deleted_at FROM users WHERE id = :user",
				new MapSqlParameterSource("user", userId),
				(rs, n) -> new AdminUserBase(rs.getLong("id"), rs.getString("provider"),
						rs.getTimestamp("created_at").toLocalDateTime(), dateTime(rs, "deleted_at"))).stream().findFirst();
	}

	@Override
	public List<AdminUserSanctionRow> findSanctions(Long userId) {
		return jdbc.query("""
				SELECT s.level, s.type, s.starts_at, s.ends_at, r.title AS shared_recipe_title
				FROM user_sanctions s
				LEFT JOIN shared_recipes r ON r.id = s.shared_recipe_id
				WHERE s.user_id = :user
				ORDER BY s.level
				""", new MapSqlParameterSource("user", userId), (rs, n) -> new AdminUserSanctionRow(
				rs.getInt("level"), rs.getString("type"), rs.getTimestamp("starts_at").toLocalDateTime(),
				dateTime(rs, "ends_at"), rs.getString("shared_recipe_title")));
	}

	/** 회원 번호 조건은 값이 있을 때만 붙인다(NULL 파라미터의 타입 추론을 피한다). */
	private static String userFilter(Long userId, MapSqlParameterSource params) {
		if (userId == null) {
			return "";
		}
		params.addValue("userId", userId);
		return " AND u.id = :userId";
	}

	private static MapSqlParameterSource params(LocalDateTime now) {
		return new MapSqlParameterSource("now", now);
	}

	private static LocalDateTime dateTime(ResultSet rs, String column) throws SQLException {
		var value = rs.getTimestamp(column);
		return value == null ? null : value.toLocalDateTime();
	}
}
