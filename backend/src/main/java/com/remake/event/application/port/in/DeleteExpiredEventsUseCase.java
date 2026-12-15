package com.remake.event.application.port.in;

/** 매일 새벽. 보관 기간(180일)이 지난 원본 이벤트를 지운다. */
public interface DeleteExpiredEventsUseCase {

	/** 지운 행 수 */
	long deleteExpiredEvents();
}
