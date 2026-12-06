package com.remake.monitoring.adapter.in.web;

import java.time.LocalDateTime;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.remake.monitoring.application.port.in.SearchMonitoringEventsUseCase;

import io.swagger.v3.oas.annotations.media.Schema;

/** API 64 이벤트 한 건. 회원은 내부 번호만 보여 준다. */
@Schema(name = "AdminEventResponse")
public record MonitoringEventResponse(
		Long id,
		LocalDateTime occurredAt,
		String eventName,
		Long userId,
		String screen,
		String source,
		String sessionId,
		String platform,
		String appVersion,
		@JsonProperty("isSeed") boolean isSeed,
		Map<String, Object> properties) {

	public static MonitoringEventResponse from(SearchMonitoringEventsUseCase.EventItem item) {
		return new MonitoringEventResponse(item.id(), item.occurredAt(), item.eventName(), item.userId(), item.screen(),
				item.source(), item.sessionId(), item.platform(), item.appVersion(), item.seed(), item.properties());
	}
}
