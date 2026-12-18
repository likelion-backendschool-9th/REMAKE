package com.remake.event.adapter.out.persistence;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.remake.event.application.port.out.DeleteEventsPort;
import com.remake.event.application.port.out.SaveEventPort;
import com.remake.event.domain.EventRecord;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

/**
 * events 테이블(Flyway V3) 저장. 프론트가 최대 50개씩 묶어 보내므로 JDBC 일괄 INSERT로 넣는다.
 * <p>
 * JPA(IDENTITY 키)로 넣으면 행마다 INSERT를 따로 보내 묶음 50개가 문장 50개가 된다.
 * 여기서는 한 번의 batchUpdate로 보내고, 드라이버 옵션 reWriteBatchedInserts(application.yml)가
 * 여러 행 INSERT 몇 문장으로 바꿔 DB 왕복을 줄인다. 생성된 id는 쓰지 않으므로 돌려받지 않는다.
 * <p>
 * 보관 기간이 지난 행은 created_at 인덱스(V54)로 찾아 나눠 지운다.
 * <p>
 * 같은 회원의 같은 client_event_id는 부분 유일 인덱스(V55)에 걸려 ON CONFLICT DO NOTHING으로 건너뛴다.
 * 프론트가 응답을 못 받은 묶음(페이지를 떠날 때 보냄)을 다시 보내도 한 번만 남는다. 같은 묶음 안의 중복도 같다.
 */
@Component
@RequiredArgsConstructor
class EventPersistenceAdapter implements SaveEventPort, DeleteEventsPort {

	private static final String DELETE_CREATED_BEFORE_SQL = """
			DELETE FROM events
			WHERE id IN (SELECT id FROM events WHERE created_at < ? LIMIT ?)
			""";

	private static final String INSERT_SQL = """
			INSERT INTO events (event_name, user_id, session_id, source, screen, properties,
			                    platform, app_version, is_seed, occurred_at, created_at, client_event_id)
			VALUES (?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?)
			ON CONFLICT (user_id, client_event_id) WHERE client_event_id IS NOT NULL DO NOTHING
			""";

	private final JdbcTemplate jdbcTemplate;
	private final JsonMapper json;
	private final Clock clock;

	@Override
	@Transactional
	public void save(EventRecord record) {
		saveAll(List.of(record));
	}

	@Override
	@Transactional
	public void saveAll(List<EventRecord> records) {
		if (records.isEmpty()) {
			return;
		}
		LocalDateTime now = LocalDateTime.now(clock);
		jdbcTemplate.batchUpdate(INSERT_SQL, records, records.size(), (ps, record) -> bind(ps, record, now));
	}

	@Override
	@Transactional
	public int deleteCreatedBefore(LocalDateTime before, int limit) {
		return jdbcTemplate.update(DELETE_CREATED_BEFORE_SQL, before, limit);
	}

	private void bind(PreparedStatement ps, EventRecord record, LocalDateTime createdAt) throws SQLException {
		ps.setString(1, record.eventName().getWireName());
		ps.setObject(2, record.userId(), Types.BIGINT);
		ps.setString(3, record.sessionId());
		ps.setString(4, record.source().name());
		ps.setString(5, record.screen());
		// 속성이 없으면 NULL(이전 JPA 저장과 같다)
		ps.setString(6, record.properties().isEmpty() ? null : json.writeValueAsString(record.properties()));
		ps.setString(7, record.platform());
		ps.setString(8, record.appVersion());
		ps.setBoolean(9, record.seed());
		ps.setObject(10, record.occurredAt());
		ps.setObject(11, createdAt);
		ps.setString(12, record.clientEventId());
	}
}
