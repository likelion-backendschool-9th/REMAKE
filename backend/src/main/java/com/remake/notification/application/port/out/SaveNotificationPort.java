package com.remake.notification.application.port.out;

import java.time.LocalDateTime;

import com.remake.notification.domain.Notification;

public interface SaveNotificationPort {

	Notification save(Notification notification);

	/** 방문 시각까지 회원에게 도착한 안 읽은 알림을 읽음 처리한다. */
	int markUnreadThrough(Long userId, LocalDateTime openedAt);
}
