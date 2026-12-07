package com.remake.notification.application.port.in;

import java.time.LocalDateTime;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.remake.notification.domain.Notification;

/**
 * API 44. 첫 페이지에서 방문 기준 시각을 발급하고 그 시점까지 도착한 알림을 읽음 처리한다.
 * 다음 페이지는 같은 기준 시각으로 조회만 한다.
 */
public interface GetNotificationsUseCase {

	NotificationPage getNotifications(Long userId, Pageable pageable, LocalDateTime openedAt);

	record NotificationPage(Page<Notification> notifications, LocalDateTime openedAt) {
	}
}
