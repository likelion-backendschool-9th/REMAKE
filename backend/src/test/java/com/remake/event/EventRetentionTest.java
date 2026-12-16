package com.remake.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.remake.event.application.port.in.DeleteExpiredEventsUseCase;
import com.remake.support.IntegrationTestSupport;

/** 원본 이벤트 180일 보관. 기본 시계는 2026-03-04 10:00(한국 시간)이라 기준은 2025-09-05 0시다. */
class EventRetentionTest extends IntegrationTestSupport {

	private static final LocalDateTime CUTOFF = LocalDateTime.of(2025, 9, 5, 0, 0);

	@Autowired
	DeleteExpiredEventsUseCase deleteExpiredEventsUseCase;

	@Test
	void 서버가_받은_시각이_180일_전보다_이른_이벤트만_지운다() {
		insertEvent("old", CUTOFF.minusDays(30), CUTOFF.minusDays(30));
		insertEvent("just_before", CUTOFF.minusSeconds(1), CUTOFF.minusSeconds(1));
		insertEvent("boundary", CUTOFF, CUTOFF);
		insertEvent("recent", CUTOFF.plusDays(100), CUTOFF.plusDays(100));
		// 화면이 보낸 시각(occurred_at)은 오래됐어도 서버가 최근에 받았으면 남긴다
		insertEvent("late_sent", CUTOFF.minusDays(10), CUTOFF.plusDays(1));

		long deleted = deleteExpiredEventsUseCase.deleteExpiredEvents();

		assertThat(deleted).isEqualTo(2);
		List<String> left = jdbcTemplate.queryForList("SELECT session_id FROM events ORDER BY id", String.class);
		assertThat(left).containsExactly("boundary", "recent", "late_sent");
	}

	@Test
	void 지울_행을_찾는_created_at_인덱스가_있다() {
		String method = jdbcTemplate.queryForObject("""
				SELECT am.amname FROM pg_class c JOIN pg_am am ON am.oid = c.relam
				WHERE c.relname = 'idx_events_created_at'
				""", String.class);
		assertThat(method).isEqualTo("btree");
	}

	private void insertEvent(String sessionId, LocalDateTime occurredAt, LocalDateTime createdAt) {
		jdbcTemplate.update("""
				INSERT INTO events (event_name, session_id, source, occurred_at, created_at)
				VALUES ('screen_viewed', ?, 'CLIENT', ?, ?)
				""", sessionId, occurredAt, createdAt);
	}
}
