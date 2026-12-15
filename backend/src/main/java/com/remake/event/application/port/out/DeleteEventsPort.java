package com.remake.event.application.port.out;

import java.time.LocalDateTime;

/** 원본 이벤트 삭제. */
public interface DeleteEventsPort {

	/** 서버가 받은 시각(created_at)이 before보다 이른 행을 최대 limit개 지운다. 지운 행 수를 돌려준다. */
	int deleteCreatedBefore(LocalDateTime before, int limit);
}
