package com.remake.notification.application.port.in;

import java.time.LocalDateTime;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.remake.notification.domain.Notification;

/**
 * API 44. 첫 페이지에서 방문 기준 시각을 발급하고 다음 페이지도 같은 기준으로 조회한다.
 */
public interface GetNotificationsUseCase {

	NotificationPage getNotifications(Long userId, Pageable pageable, LocalDateTime openedAt);

	record NotificationPage(Page<Notification> notifications, LocalDateTime openedAt) {
	}
}
