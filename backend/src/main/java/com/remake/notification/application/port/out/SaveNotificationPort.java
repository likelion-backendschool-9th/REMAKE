package com.remake.notification.application.port.out;

import java.time.LocalDateTime;

import com.remake.notification.domain.Notification;

public interface SaveNotificationPort {

	Notification save(Notification notification);

	/** 회원 소유의 미읽음 알림 한 건만 읽음 처리한다. */
	void markRead(Long userId, Long notificationId, LocalDateTime readAt);
}
