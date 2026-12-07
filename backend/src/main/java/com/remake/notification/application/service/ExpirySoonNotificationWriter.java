package com.remake.notification.application.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.remake.event.application.port.in.EventTrackCommand;
import com.remake.event.application.port.in.EventTracker;
import com.remake.event.domain.EventName;
import com.remake.ingredient.domain.ExpiringIngredient;
import com.remake.notification.application.port.out.LoadNotificationPort;
import com.remake.notification.application.port.out.SaveNotificationPort;
import com.remake.notification.domain.Notification;
import com.remake.notification.domain.NotificationMessages;
import com.remake.notification.domain.NotificationType;
import com.remake.user.application.port.in.GetUserUseCase;
import com.remake.user.domain.User;

import lombok.RequiredArgsConstructor;

/**
 * 등록·기한 변경 직후 임박 알림 한 건 저장(#621). 재료마다 새 트랜잭션이다. 같은 순간 배치나 다른 요청이 먼저 만들었으면
 * 하루 1건 고유 인덱스에서 건너뛴다(ON CONFLICT). 커밋 뒤(afterCommit)에 불리므로 원래 트랜잭션에 합류하지 않도록 REQUIRES_NEW를 쓴다.
 * 문구·확인·이벤트는 09:00 배치({@link NotificationService#runExpiryNotificationBatch()})와 같다.
 */
@Component
@RequiredArgsConstructor
class ExpirySoonNotificationWriter {

	private final LoadNotificationPort loadNotificationPort;
	private final SaveNotificationPort saveNotificationPort;
	private final GetUserUseCase getUserUseCase;
	private final EventTracker eventTracker;
	private final Clock clock;

	/** 만들었으면 true. 알림을 끈 회원이거나 오늘 알림이 이미 있으면(동시에 다른 쪽이 먼저 만든 경우 포함) false */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public boolean createIfAbsent(ExpiringIngredient item, boolean seed) {
		boolean enabled = getUserUseCase.getUser(item.userId())
				.filter(User::isActive)
				.map(User::notificationEnabled)
				.orElse(false);
		if (!enabled) {
			return false;
		}
		if (loadNotificationPort.existsExpirySoonOnDate(item.userId(), item.ingredientId(), LocalDate.now(clock))) {
			return false;
		}
		if (!saveNotificationPort.saveExpirySoonIfAbsent(Notification.createExpirySoon(
				item.userId(), item.ingredientId(), NotificationMessages.expirySoon(item.name())))) {
			return false;
		}
		eventTracker.track(
				EventName.NOTIFICATION_SENT,
				null,
				Map.of(
						"notification_type", NotificationType.EXPIRY_SOON.eventValue(),
						"batch_count", 1L),
				seed ? EventTrackCommand.ofSeed(item.userId()) : EventTrackCommand.ofUser(item.userId()));
		return true;
	}
}
