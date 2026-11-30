package com.remake.admin.application.port.out;

import java.time.LocalDateTime;
import java.util.Map;

import org.springframework.data.domain.Page;

/** events 원본 검색. 정렬은 occurred_at DESC, id DESC. */
public interface SearchAdminEventsPort {

	Page<Row> search(String name, Long userId, String source, boolean excludeSeed, int page, int size);

	record Row(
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
