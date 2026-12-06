package com.remake.notification.adapter.in.web;

import java.time.LocalDateTime;

import com.remake.notification.domain.Notification;
import com.remake.notification.domain.NotificationType;

import io.swagger.v3.oas.annotations.media.Schema;

// mealPlanId는 완성·실패 알림만 값을 주고 나머지는 null(API 44).
// read는 이번에 목록을 불러오기 전에 이미 읽은 알림인지. 화면이 읽은 알림을 흐린 글자로 보인다.
record NotificationResponse(
		Long id,
		NotificationType type,
		String message,
		@Schema(nullable = true, description = "MEAL_PLAN_COMPLETED·MEAL_PLAN_FAILED일 때만. 그 외 null") Long mealPlanId,
		@Schema(description = "이번에 목록을 불러오기 전에 이미 읽은 알림이면 true") boolean read,
		LocalDateTime createdAt) {

	static NotificationResponse from(Notification notification) {
		return new NotificationResponse(
				notification.id(),
				notification.type(),
				notification.message(),
				notification.mealPlanIdForResponse(),
				!notification.isUnread(),
				notification.createdAt());
	}
}
