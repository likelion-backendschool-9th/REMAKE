package com.remake.notification.application.port.out;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.remake.notification.domain.Notification;

public interface LoadNotificationPort {

	Page<Notification> findByUserIdAt(Long userId, LocalDateTime openedAt, Pageable pageable);

	Optional<LocalDateTime> findLatestReadAt(Long userId);

	Optional<Notification> findLatestByUserId(Long userId);

	long countUnreadByUserId(Long userId);

	/** 안 읽은 알림을 최신순으로 최대 limit건. 알림 띠 순환용. */
	List<Notification> findUnreadByUserId(Long userId, int limit);

	boolean existsExpirySoonOnDate(Long userId, Long ingredientId, LocalDate date);

	boolean existsExpiredOnDate(Long userId, LocalDate date);
}
