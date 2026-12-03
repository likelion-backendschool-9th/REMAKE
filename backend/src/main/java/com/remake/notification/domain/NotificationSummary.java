package com.remake.notification.domain;

/**
 * 상단 알림 띠·식단표 생성 감시용 요약.
 * latestType·latestId·latestMealPlanId로 완성·실패를 문구 문자열 없이 판정한다(#480·식단표 결과 토스트).
 */
public record NotificationSummary(
		Long latestId,
		String latestMessage,
		NotificationType latestType,
		Long latestMealPlanId,
		long unreadCount) {

	public static NotificationSummary empty() {
		return new NotificationSummary(null, null, null, null, 0);
	}

	public static NotificationSummary from(Notification latest, long unreadCount) {
		return new NotificationSummary(
				latest.id(),
				latest.message(),
				latest.type(),
				latest.mealPlanIdForResponse(),
				unreadCount);
	}
}
