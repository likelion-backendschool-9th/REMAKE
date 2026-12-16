package com.remake.event.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.remake.event.application.port.out.DeleteEventsPort;

class EventRetentionServiceTest {

	/** 2026-03-04 10:00 한국 시간 */
	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-03-04T01:00:00Z"), ZoneId.of("Asia/Seoul"));

	@Test
	void 한국_시간_오늘_0시_기준_180일_전보다_이른_행을_묶음이_덜_찰_때까지_나눠_지운다() {
		FakeDeletePort port = new FakeDeletePort(EventRetentionService.CHUNK_SIZE, EventRetentionService.CHUNK_SIZE, 3);

		long deleted = new EventRetentionService(port, CLOCK).deleteExpiredEvents();

		assertThat(deleted).isEqualTo(EventRetentionService.CHUNK_SIZE * 2L + 3);
		assertThat(port.calls).hasSize(3);
		assertThat(port.calls).allSatisfy(before -> assertThat(before).isEqualTo(LocalDateTime.of(2025, 9, 5, 0, 0)));
	}

	@Test
	void 지울_행이_없으면_한_번만_보고_끝낸다() {
		FakeDeletePort port = new FakeDeletePort(0);

		assertThat(new EventRetentionService(port, CLOCK).deleteExpiredEvents()).isZero();
		assertThat(port.calls).hasSize(1);
	}

	private static final class FakeDeletePort implements DeleteEventsPort {
		private final Deque<Integer> results = new ArrayDeque<>();
		private final List<LocalDateTime> calls = new ArrayList<>();

		FakeDeletePort(Integer... results) {
			this.results.addAll(List.of(results));
		}

		@Override
		public int deleteCreatedBefore(LocalDateTime before, int limit) {
			assertThat(limit).isEqualTo(EventRetentionService.CHUNK_SIZE);
			calls.add(before);
			return results.isEmpty() ? 0 : results.poll();
		}
	}
}
