package com.remake.event.application.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;

import org.springframework.stereotype.Service;

import com.remake.event.application.port.in.DeleteExpiredEventsUseCase;
import com.remake.event.application.port.out.DeleteEventsPort;

import lombok.RequiredArgsConstructor;

/**
 * 원본 이벤트 180일 보관(events.md Retention). 서버가 받은 시각(created_at)이 오늘(한국 시간) 0시 기준 180일 전보다 이른 행을 지운다.
 * occurred_at은 화면이 보낸 시각이라 기기 시계에 따라 어긋날 수 있어 기준으로 쓰지 않는다.
 * 한 번에 다 지우면 트랜잭션·잠금·WAL이 한꺼번에 커지므로 {@link #CHUNK_SIZE}행씩 나눠 지우고 묶음마다 따로 커밋한다.
 * 블루·그린 두 슬롯이 함께 돌아도 같은 행을 두 번 지우지 않는다(먼저 지운 쪽이 이기고, 다른 쪽은 남은 행만 지운다).
 */
@Service
@RequiredArgsConstructor
public class EventRetentionService implements DeleteExpiredEventsUseCase {

	static final int RETENTION_DAYS = 180;
	static final int CHUNK_SIZE = 10_000;

	private final DeleteEventsPort deleteEventsPort;
	private final Clock clock;

	@Override
	public long deleteExpiredEvents() {
		LocalDateTime before = LocalDate.now(clock).minusDays(RETENTION_DAYS).atStartOfDay();
		long total = 0;
		int deleted;
		do {
			deleted = deleteEventsPort.deleteCreatedBefore(before, CHUNK_SIZE);
			total += deleted;
		} while (deleted == CHUNK_SIZE);
		return total;
	}
}
