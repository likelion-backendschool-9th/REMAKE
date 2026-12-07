package com.remake.notification.adapter.in.web;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.remake.global.common.PageResponse;
import com.remake.global.config.OpenApiConfig;
import com.remake.global.web.LoginUserId;
import com.remake.notification.application.port.in.GetNotificationSummaryUseCase;
import com.remake.notification.application.port.in.GetNotificationsUseCase;
import com.remake.notification.application.port.in.MarkNotificationReadUseCase;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@Tag(name = "알림")
@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
@RestController
@RequestMapping("/api/v1/user/notifications")
@RequiredArgsConstructor
public class NotificationController {

	private final GetNotificationSummaryUseCase getNotificationSummaryUseCase;
	private final GetNotificationsUseCase getNotificationsUseCase;
	private final MarkNotificationReadUseCase markNotificationReadUseCase;
	private final Clock clock;

	@Operation(summary = "알림 요약", description = "상단 알림 띠용. 가장 최근 문구와 안 읽은 수.")
	@GetMapping("/summary")
	public NotificationSummaryResponse summary(@LoginUserId Long userId) {
		return NotificationSummaryResponse.from(getNotificationSummaryUseCase.getSummary(userId));
	}

	@Operation(summary = "알림 목록", description = "최근 것부터 조회하며 읽음 상태를 바꾸지 않습니다. 같은 openedAt으로 방문 중 도착한 알림을 제외합니다.")
	@GetMapping
	public NotificationPageResponse list(
			@LoginUserId Long userId,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			@Parameter(description = "다음 페이지 요청에서는 첫 페이지 응답의 openedAt을 그대로 전달")
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime openedAt) {
		Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
		LocalDateTime requestedSnapshot = openedAt == null ? null
				: openedAt.atZoneSameInstant(clock.getZone()).toLocalDateTime();
		var result = getNotificationsUseCase.getNotifications(userId, pageable, requestedSnapshot);
		var response = PageResponse.from(result.notifications(), NotificationResponse::from);
		// 목록의 일반 시각 필드와 달리, 후속 요청에서 같은 기준을 복원하도록 마이크로초를 보존한다.
		String snapshot = result.openedAt().atZone(clock.getZone()).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
		return new NotificationPageResponse(response.content(), response.page(), response.size(),
				response.totalElements(), response.hasNext(), snapshot);
	}

	@Operation(summary = "알림 한 건 읽음 처리", description = "로그인한 회원의 미읽음 알림 한 건만 읽음 처리합니다. 같은 요청을 반복해도 최초 읽음 시각을 유지합니다.")
	@PatchMapping("/{notificationId}/read")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void markRead(@LoginUserId Long userId, @PathVariable Long notificationId) {
		markNotificationReadUseCase.markNotificationRead(userId, notificationId);
	}

	record NotificationPageResponse(List<NotificationResponse> content, int page, int size, long totalElements,
			boolean hasNext,
			@Schema(description = "방문 기준 시각. 다음 페이지에 소수 초까지 그대로 전달", format = "date-time") String openedAt) {
	}
}
