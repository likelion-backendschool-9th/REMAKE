package com.remake.notification.application.port.in;

public interface MarkNotificationReadUseCase {

	void markNotificationRead(Long userId, Long notificationId);
}
