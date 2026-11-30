package com.remake.admin.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.remake.admin.application.port.out.SearchAdminEventsPort;

import tools.jackson.databind.json.JsonMapper;

/** events 원본 검색. 회원 번호 외의 개인정보는 컬럼에 없다. */
@Component
class AdminEventSearchPersistenceAdapter implements SearchAdminEventsPort {

	private final NamedParameterJdbcTemplate jdbc;
	private final JsonMapper json;

	AdminEventSearchPersistenceAdapter(NamedParameterJdbcTemplate jdbc, JsonMapper json) {
		this.jdbc = jdbc;
		this.json = json;
	}

	@Override
	public Page<Row> search(String name, Long userId, String source, boolean excludeSeed, int page, int size) {
		StringBuilder where = new StringBuilder(" WHERE 1 = 1");
		MapSqlParameterSource params = new MapSqlParameterSource()
				.addValue("size", size)
				.addValue("offset", (long) page * size);
		if (excludeSeed) {
			where.append(" AND e.is_seed = false");
		}
		if (name != null) {
			where.append(" AND e.event_name = :name");
			params.addValue("name", name);
		}
		if (userId != null) {
			where.append(" AND e.user_id = :userId");
			params.addValue("userId", userId);
		}
		if (source != null) {
			where.append(" AND e.source = :source");
			params.addValue("source", source);
		}
		Long total = jdbc.queryForObject("SELECT COUNT(*) FROM events e" + where, params, Long.class);
		var rows = jdbc.query("""
				SELECT e.id, e.occurred_at, e.event_name, e.user_id, e.screen, e.source, e.session_id,
				       e.platform, e.app_version, e.is_seed, e.properties
				FROM events e
				""" + where + """
				 ORDER BY e.occurred_at DESC, e.id DESC
				 LIMIT :size OFFSET :offset
				""", params, (rs, number) -> map(rs));
		return new PageImpl<>(rows, PageRequest.of(page, size), total == null ? 0 : total);
	}

	private Row map(ResultSet rs) throws SQLException {
		return new Row(rs.getLong("id"), rs.getObject("occurred_at", LocalDateTime.class), rs.getString("event_name"),
				rs.getObject("user_id", Long.class), rs.getString("screen"), rs.getString("source"),
				rs.getString("session_id"), rs.getString("platform"), rs.getString("app_version"),
				rs.getBoolean("is_seed"), properties(rs.getObject("properties")));
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> properties(Object raw) {
		if (raw == null) {
			return null;
		}
		String jsonText = raw.toString();
		if (jsonText.isBlank()) {
			return null;
		}
		return json.readValue(jsonText, Map.class);
	}
}
