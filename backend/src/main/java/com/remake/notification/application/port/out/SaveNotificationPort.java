package com.remake.notification.application.port.out;

import java.time.LocalDateTime;

import com.remake.notification.domain.Notification;

public interface SaveNotificationPort {

	Notification save(Notification notification);

	/**
	 * 임박 알림을 저장한다. 같은 회원·재료·날짜의 임박 알림이 이미 있으면(하루 1건 고유 인덱스) 저장하지 않고 false.
	 * 예외를 내지 않으므로, 확인한 뒤 다른 트랜잭션이 먼저 저장해도 호출한 트랜잭션은 롤백되지 않는다.
	 */
	boolean saveExpirySoonIfAbsent(Notification notification);

	/** 회원 소유의 미읽음 알림 한 건만 읽음 처리한다. */
	void markRead(Long userId, Long notificationId, LocalDateTime readAt);
}
