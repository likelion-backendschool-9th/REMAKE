package com.remake.event.adapter.in.scheduler;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.remake.event.application.port.in.DeleteExpiredEventsUseCase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 매일 새벽 3시 30분(한국 시간) 보관 기간(180일)이 지난 원본 이벤트 삭제. 다른 새벽 정리 작업(3시·3시 10분·20분·40분)과 겹치지 않게 둔다. */
@Slf4j
@Component
@RequiredArgsConstructor
class EventRetentionScheduler {

	private final DeleteExpiredEventsUseCase deleteExpiredEventsUseCase;

	@Scheduled(cron = "0 30 3 * * *", zone = "Asia/Seoul")
	void deleteExpiredEvents() {
		long deleted = deleteExpiredEventsUseCase.deleteExpiredEvents();
		log.info("오래된 이벤트 정리 완료 deleted={}", deleted);
	}
}
