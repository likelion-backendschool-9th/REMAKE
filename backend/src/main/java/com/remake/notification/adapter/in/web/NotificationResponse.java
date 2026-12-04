package com.remake.notification.adapter.in.web;

import java.time.LocalDateTime;

import com.remake.notification.domain.Notification;
import com.remake.notification.domain.NotificationType;

import io.swagger.v3.oas.annotations.media.Schema;

// mealPlanId는 완성·실패 알림만 값을 주고 나머지는 null(API 44).
record NotificationResponse(
		Long id,
		NotificationType type,
		String message,
		@Schema(nullable = true, description = "MEAL_PLAN_COMPLETED·MEAL_PLAN_FAILED일 때만. 그 외 null") Long mealPlanId,
		LocalDateTime createdAt) {

	static NotificationResponse from(Notification notification) {
		return new NotificationResponse(
				notification.id(),
				notification.type(),
				notification.message(),
				notification.mealPlanIdForResponse(),
				notification.createdAt());
	}
}
