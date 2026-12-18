package com.remake.event.adapter.in.web;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * POST /api/v1/user/events 요청 본문.
 * 배치 크기 상한(50)은 서비스에서 EVENT_BATCH_TOO_LARGE로 검사한다(@Size는 400이라 쓰지 않음).
 * clientEventId는 프론트가 이벤트마다 만든 id다. 같은 회원의 같은 id는 한 번만 저장한다(다시 보낸 묶음 거르기).
 * 없거나 형식이 틀리면 거르지 않고 저장한다(이전 앱).
 */
public record EventIngestRequest(@NotNull @Valid List<EventItem> events) {

	public record EventItem(
			@NotBlank String name,
			String screen,
			Map<String, Object> properties,
			LocalDateTime occurredAt,
			String sessionId,
			String clientEventId) {
	}
}
