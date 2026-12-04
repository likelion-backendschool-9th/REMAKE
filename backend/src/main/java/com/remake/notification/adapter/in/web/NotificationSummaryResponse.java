package com.remake.notification.adapter.in.web;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.remake.notification.domain.NotificationSummary;
import com.remake.notification.domain.NotificationType;

import io.swagger.v3.oas.annotations.media.Schema;

@JsonInclude(JsonInclude.Include.NON_NULL)
record NotificationSummaryResponse(
		@Schema(nullable = true) Long latestId,
		@Schema(nullable = true) String latestMessage,
		@Schema(nullable = true) NotificationType latestType,
		@Schema(nullable = true, description = "MEAL_PLAN_COMPLETED·MEAL_PLAN_FAILED일 때만. 그 외 null") Long latestMealPlanId,
		long unreadCount,
		List<String> unreadMessages) {

	static NotificationSummaryResponse from(NotificationSummary summary) {
		return new NotificationSummaryResponse(
				summary.latestId(),
				summary.latestMessage(),
				summary.latestType(),
				summary.latestMealPlanId(),
				summary.unreadCount(),
				summary.unreadMessages());
	}
}
