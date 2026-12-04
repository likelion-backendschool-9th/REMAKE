package com.remake.notification.domain;

import java.util.List;

/**
 * 상단 알림 띠·식단표 생성 감시용 요약.
 * latestId·latestType·latestMealPlanId로 완성·실패를 문구 문자열 없이 판정하고(#480),
 * unreadMessages로 띠 세로 페이드를 돌린다(#525).
 */
public record NotificationSummary(
		Long latestId,
		String latestMessage,
		NotificationType latestType,
		Long latestMealPlanId,
		long unreadCount,
		List<String> unreadMessages) {

	public static NotificationSummary empty() {
		return new NotificationSummary(null, null, null, null, 0, List.of());
	}

	public static NotificationSummary from(Notification latest, long unreadCount, List<String> unreadMessages) {
		return new NotificationSummary(
				latest.id(),
				latest.message(),
				latest.type(),
				latest.mealPlanIdForResponse(),
				unreadCount,
				unreadMessages);
	}
}
