package com.remake.notification.domain;

import java.util.List;

/** 상단 알림 띠용. 최근 문구, 안 읽은 수, 안 읽은 문구(최신순·최대 5). */
public record NotificationSummary(String latestMessage, long unreadCount, List<String> unreadMessages) {

	public static NotificationSummary empty() {
		return new NotificationSummary(null, 0, List.of());
	}
}
