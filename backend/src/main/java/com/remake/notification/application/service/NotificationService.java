package com.remake.notification.application.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.remake.event.application.port.in.EventTrackCommand;
import com.remake.event.application.port.in.EventTracker;
import com.remake.event.domain.EventName;
import com.remake.ingredient.application.port.in.GetExpiryAlertIngredientsUseCase;
import com.remake.ingredient.domain.ExpiredIngredient;
import com.remake.ingredient.domain.ExpiredIngredientCount;
import com.remake.ingredient.domain.ExpiringIngredient;
import com.remake.notification.application.port.in.CleanupOldNotificationsUseCase;
import com.remake.notification.application.port.in.CreateExpirySoonNotificationUseCase;
import com.remake.notification.application.port.in.CreateMealPlanNotificationUseCase;
import com.remake.notification.application.port.in.DeleteUserNotificationsUseCase;
import com.remake.notification.application.port.in.GetNotificationSummaryUseCase;
import com.remake.notification.application.port.in.GetNotificationsUseCase;
import com.remake.notification.application.port.in.MarkNotificationReadUseCase;
import com.remake.notification.application.port.in.RunExpiryNotificationBatchUseCase;
import com.remake.notification.application.port.out.DeleteNotificationPort;
import com.remake.notification.application.port.out.LoadNotificationPort;
import com.remake.notification.application.port.out.SaveNotificationPort;
import com.remake.notification.domain.MealPlanFailReason;
import com.remake.notification.domain.Notification;
import com.remake.notification.domain.NotificationMessages;
import com.remake.notification.domain.NotificationSummary;
import com.remake.notification.domain.NotificationType;
import com.remake.recipe.application.port.in.GetUnsavedRecipesExpiringOnUseCase;
import com.remake.recipe.domain.UnsavedRecipeExpiryCount;
import com.remake.user.application.port.in.GetUserUseCase;
import com.remake.user.domain.User;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService implements GetNotificationSummaryUseCase, GetNotificationsUseCase,
		RunExpiryNotificationBatchUseCase, CleanupOldNotificationsUseCase, CreateMealPlanNotificationUseCase,
		DeleteUserNotificationsUseCase, CreateExpirySoonNotificationUseCase, MarkNotificationReadUseCase {

	private static final int RETENTION_DAYS = 30;
	/** 알림 띠에서 세로 페이드로 돌릴 안 읽은 문구 상한 */
	private static final int UNREAD_BANNER_LIMIT = 5;

	private final LoadNotificationPort loadNotificationPort;
	private final SaveNotificationPort saveNotificationPort;
	private final DeleteNotificationPort deleteNotificationPort;
	private final GetExpiryAlertIngredientsUseCase getExpiryAlertIngredientsUseCase;
	private final GetUnsavedRecipesExpiringOnUseCase getUnsavedRecipesExpiringOnUseCase;
	private final GetUserUseCase getUserUseCase;
	private final EventTracker eventTracker;
	private final ExpirySoonNotificationWriter expirySoonNotificationWriter;
	private final Clock clock;

	@Override
	@Transactional(readOnly = true)
	public NotificationSummary getSummary(Long userId) {
		List<Notification> unread = loadNotificationPort.findUnreadByUserId(userId, UNREAD_BANNER_LIMIT);
		List<String> unreadMessages = unread.stream().map(Notification::message).toList();
		// 상한에 도달했을 때만 전체 수를 센다. 그 사이 읽음 처리가 되어도 이미 조회한 문구 수를 하한으로 둔다.
		long unreadCount = unread.size() < UNREAD_BANNER_LIMIT
				? unread.size()
				: Math.max(loadNotificationPort.countUnreadByUserId(userId), unread.size());
		// 식단표 생성 감시는 읽음 여부와 상관없이 가장 최근 알림을 사용한다.
		return loadNotificationPort.findLatestByUserId(userId)
				.map(latest -> NotificationSummary.from(latest, unreadCount, unreadMessages))
				.orElseGet(NotificationSummary::empty);
	}

	@Override
	@Transactional(readOnly = true)
	public NotificationPage getNotifications(Long userId, Pageable pageable, LocalDateTime openedAt) {
		LocalDateTime snapshot = !pageable.hasPrevious() || openedAt == null
				? LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS).plus(1, ChronoUnit.MICROS)
				: openedAt;
		return new NotificationPage(loadNotificationPort.findByUserIdAt(userId, snapshot, pageable), snapshot);
	}

	@Override
	@Transactional
	public void markNotificationRead(Long userId, Long notificationId) {
		saveNotificationPort.markRead(userId, notificationId, LocalDateTime.now(clock));
	}

	@Override
	@Transactional
	public void runExpiryNotificationBatch() {
		LocalDate today = LocalDate.now(clock);
		Map<Long, Boolean> notificationEnabledCache = new HashMap<>();

		List<ExpiringIngredient> expiring = getExpiryAlertIngredientsUseCase.getExpiringIngredients();
		for (ExpiringIngredient item : expiring) {
			if (!isNotificationEnabled(item.userId(), notificationEnabledCache)) {
				continue;
			}
			if (loadNotificationPort.existsExpirySoonOnDate(item.userId(), item.ingredientId(), today)) {
				continue;
			}
			// 위 확인 뒤 저장 직후 알림(#621)이 같은 재료를 먼저 커밋할 수 있다. 그 건만 건너뛰고 이벤트도 남기지 않는다.
			// 예외로 처리하면 배치 트랜잭션 전체(다른 재료·회원 알림)가 롤백되므로 ON CONFLICT로 넘긴다
			Notification created = Notification.createExpirySoon(
					item.userId(),
					item.ingredientId(),
					NotificationMessages.expirySoon(item.name()));
			if (saveNotificationPort.saveExpirySoonIfAbsent(created)) {
				trackNotificationSent(created.userId(), NotificationType.EXPIRY_SOON, 1);
			}
		}

		List<ExpiredIngredientCount> expiredCounts = getExpiryAlertIngredientsUseCase.getExpiredIngredientCounts();
		Set<Long> usersWithNewExpired = new HashSet<>();
		for (ExpiredIngredientCount row : expiredCounts) {
			if (!isNotificationEnabled(row.userId(), notificationEnabledCache)) {
				continue;
			}
			if (loadNotificationPort.existsExpiredOnDate(row.userId(), today)) {
				continue;
			}
			// 배포 중 다른 서버 배치가 같은 회원 알림을 먼저 넣어도(#696) 그 회원만 건너뛰고 나머지를 이어 간다
			Notification created = Notification.createExpired(
					row.userId(),
					NotificationMessages.expired(row.count()));
			if (saveNotificationPort.saveExpiredIfAbsent(created)) {
				trackNotificationSent(created.userId(), NotificationType.EXPIRED, row.count());
				usersWithNewExpired.add(row.userId());
			}
		}

		// 어제 만료 재료 이벤트는, 오늘 EXPIRED 알림을 새로 만든 회원에 대해서만 보낸다(재실행 중복 방지).
		List<ExpiredIngredient> expiredYesterday = getExpiryAlertIngredientsUseCase.getIngredientsExpiredYesterday();
		for (ExpiredIngredient item : expiredYesterday) {
			if (!usersWithNewExpired.contains(item.userId())) {
				continue;
			}
			trackIngredientExpired(item);
		}

		// 저장하지 않은 레시피 만료 전날 묶음 알림(#683). 알림 끔·하루 1건·MEAL_PLAN 제외(#682 확정).
		LocalDate tomorrow = today.plusDays(1);
		List<UnsavedRecipeExpiryCount> recipeExpiring =
				getUnsavedRecipesExpiringOnUseCase.getCountsExpiringOn(tomorrow);
		for (UnsavedRecipeExpiryCount row : recipeExpiring) {
			if (!isNotificationEnabled(row.userId(), notificationEnabledCache)) {
				continue;
			}
			if (loadNotificationPort.existsRecipeExpiringOnDate(row.userId(), today)) {
				continue;
			}
			Notification created = Notification.createRecipeExpiring(
					row.userId(),
					NotificationMessages.recipeExpiring(row.count()));
			saveAndTrack(created, NotificationType.RECIPE_EXPIRING, row.count());
		}
	}

	@Override
	public void notifyExpirySoonAfterCommit(List<ExpiringIngredient> ingredients, boolean seed) {
		if (ingredients == null || ingredients.isEmpty()) {
			return;
		}
		List<ExpiringIngredient> targets = List.copyOf(ingredients);
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					createExpirySoon(targets, seed);
				}
			});
			return;
		}
		createExpirySoon(targets, seed);
	}

	/** 재료마다 따로 저장하고, 실패는 기록만 한다. 재료 등록·수정은 이미 커밋되어 되돌리지 않는다 */
	private void createExpirySoon(List<ExpiringIngredient> targets, boolean seed) {
		for (ExpiringIngredient item : targets) {
			try {
				expirySoonNotificationWriter.createIfAbsent(item, seed);
			}
			catch (RuntimeException e) {
				log.warn("등록 직후 임박 알림 생성 실패 ingredientId={}", item.ingredientId(), e);
			}
		}
	}

	@Override
	@Transactional
	public int cleanupOldNotifications() {
		LocalDateTime before = LocalDate.now(clock).minusDays(RETENTION_DAYS).atStartOfDay();
		return deleteNotificationPort.deleteCreatedBefore(before);
	}

	@Override
	@Transactional
	public void deleteUserNotifications(Long userId) {
		deleteNotificationPort.deleteByUserId(userId);
	}

	@Override
	@Transactional
	public void notifyMealPlanCompleted(Long userId, Long mealPlanId, LocalDate startDate, int generatedDays,
			int maxDays, int cartAddedCount) {
		Notification created = Notification.createMealPlanCompleted(
				userId,
				mealPlanId,
				NotificationMessages.mealPlanCompleted(startDate, generatedDays, maxDays, cartAddedCount));
		saveAndTrack(created, NotificationType.MEAL_PLAN_COMPLETED, 1);
	}

	@Override
	@Transactional
	public void notifyMealPlanFailed(Long userId, Long mealPlanId, MealPlanFailReason reason) {
		Notification created = Notification.createMealPlanFailed(
				userId,
				mealPlanId,
				NotificationMessages.mealPlanFailed(reason));
		saveAndTrack(created, NotificationType.MEAL_PLAN_FAILED, 1);
	}

	private boolean isNotificationEnabled(Long userId, Map<Long, Boolean> cache) {
		return cache.computeIfAbsent(userId, id -> getUserUseCase.getUser(id)
				.filter(User::isActive)
				.map(User::notificationEnabled)
				.orElse(false));
	}

	private void saveAndTrack(Notification notification, NotificationType type, long batchCount) {
		saveNotificationPort.save(notification);
		trackNotificationSent(notification.userId(), type, batchCount);
	}

	private void trackNotificationSent(Long userId, NotificationType type, long batchCount) {
		eventTracker.track(
				EventName.NOTIFICATION_SENT,
				null,
				Map.of(
						"notification_type", type.eventValue(),
						"batch_count", batchCount),
				EventTrackCommand.ofUser(userId));
	}

	private void trackIngredientExpired(ExpiredIngredient item) {
		eventTracker.track(
				EventName.INGREDIENT_EXPIRED,
				null,
				Map.of(
						"category_code", item.categoryCode().name(),
						"has_price", item.hasPrice()),
				EventTrackCommand.ofUser(item.userId()));
	}
}
