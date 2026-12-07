package com.remake.monitoring.application.port.in;

import java.time.LocalDateTime;
import java.util.Map;

import com.remake.global.common.PageResponse;

/** 이벤트 로그 검색(API 64). 최신 occurred_at, id 순. 잘못된 source·페이지는 INVALID_INPUT. */
public interface SearchMonitoringEventsUseCase {

	PageResponse<EventItem> search(String name, Long userId, String source, boolean excludeSeed, int page, int size);

	record EventItem(
			Long id,
			LocalDateTime occurredAt,
			String eventName,
			Long userId,
			String screen,
			String source,
			String sessionId,
			String platform,
			String appVersion,
			boolean seed,
			Map<String, Object> properties) {
	}
}
