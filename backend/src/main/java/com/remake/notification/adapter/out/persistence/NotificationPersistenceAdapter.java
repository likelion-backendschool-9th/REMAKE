package com.remake.notification.adapter.out.persistence;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

import com.remake.notification.application.port.out.DeleteNotificationPort;
import com.remake.notification.application.port.out.LoadNotificationPort;
import com.remake.notification.application.port.out.SaveNotificationPort;
import com.remake.notification.domain.Notification;
import com.remake.notification.domain.NotificationType;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class NotificationPersistenceAdapter implements LoadNotificationPort, SaveNotificationPort, DeleteNotificationPort {

	private final NotificationJpaRepository notificationJpaRepository;
	private final Clock clock;

	@Override
	public Page<Notification> findByUserIdAt(Long userId, LocalDateTime openedAt, Pageable pageable) {
		return notificationJpaRepository.findByUserIdAndCreatedAtLessThanEqualOrderByCreatedAtDescIdDesc(
				userId, openedAt, pageable)
				.map(NotificationJpaEntity::toDomain);
	}

	@Override
	public Optional<Notification> findLatestByUserId(Long userId) {
		return notificationJpaRepository.findFirstByUserIdOrderByCreatedAtDescIdDesc(userId)
				.map(NotificationJpaEntity::toDomain);
	}

	@Override
	public long countUnreadByUserId(Long userId) {
		return notificationJpaRepository.countByUserIdAndReadAtIsNull(userId);
	}

	@Override
	public List<Notification> findUnreadByUserId(Long userId, int limit) {
		return notificationJpaRepository
				.findByUserIdAndReadAtIsNullOrderByCreatedAtDescIdDesc(userId, PageRequest.of(0, limit))
				.stream()
				.map(NotificationJpaEntity::toDomain)
				.toList();
	}

	@Override
	public boolean existsExpirySoonOnDate(Long userId, Long ingredientId, LocalDate date) {
		return notificationJpaRepository.existsExpirySoonOnDay(
				userId,
				NotificationType.EXPIRY_SOON,
				ingredientId,
				date.atStartOfDay(),
				date.plusDays(1).atStartOfDay());
	}

	@Override
	public boolean existsExpiredOnDate(Long userId, LocalDate date) {
		return notificationJpaRepository.existsTypeOnDay(
				userId,
				NotificationType.EXPIRED,
				date.atStartOfDay(),
				date.plusDays(1).atStartOfDay());
	}

	@Override
	public boolean existsRecipeExpiringOnDate(Long userId, LocalDate date) {
		return notificationJpaRepository.existsTypeOnDay(
				userId,
				NotificationType.RECIPE_EXPIRING,
				date.atStartOfDay(),
				date.plusDays(1).atStartOfDay());
	}

	@Override
	public Notification save(Notification notification) {
		NotificationJpaEntity saved = notificationJpaRepository.save(NotificationJpaEntity.from(notification));
		return saved.toDomain();
	}

	@Override
	public boolean saveExpirySoonIfAbsent(Notification notification) {
		if (notification.type() != NotificationType.EXPIRY_SOON) {
			throw new IllegalArgumentException("EXPIRY_SOON 알림만 저장한다: " + notification.type());
		}
		// 네이티브 INSERT라 JPA 감사가 created_at을 넣지 않는다. 감사와 같은 Clock으로 직접 넣는다
		return notificationJpaRepository.insertExpirySoonIfAbsent(
				notification.userId(),
				notification.ingredientId(),
				notification.message(),
				LocalDateTime.now(clock)) == 1;
	}

	@Override
	public boolean saveExpiredIfAbsent(Notification notification) {
		if (notification.type() != NotificationType.EXPIRED) {
			throw new IllegalArgumentException("EXPIRED 알림만 저장한다: " + notification.type());
		}
		return notificationJpaRepository.insertExpiredIfAbsent(
				notification.userId(),
				notification.message(),
				LocalDateTime.now(clock)) == 1;
	}

	@Override
	public void markRead(Long userId, Long notificationId, LocalDateTime readAt) {
		notificationJpaRepository.markRead(userId, notificationId, readAt);
	}

	@Override
	public int deleteCreatedBefore(LocalDateTime before) {
		return notificationJpaRepository.deleteByCreatedAtBefore(before);
	}

	@Override
	public int deleteByUserId(Long userId) {
		return notificationJpaRepository.deleteByUserId(userId);
	}
}
