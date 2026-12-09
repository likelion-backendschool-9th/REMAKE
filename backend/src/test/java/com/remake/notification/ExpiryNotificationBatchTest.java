package com.remake.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.remake.ingredient.domain.ExpiringIngredient;
import com.remake.notification.application.port.in.CleanupOldNotificationsUseCase;
import com.remake.notification.application.port.in.CreateExpirySoonNotificationUseCase;
import com.remake.notification.application.port.in.RunExpiryNotificationBatchUseCase;
import com.remake.support.IntegrationTestSupport;

class ExpiryNotificationBatchTest extends IntegrationTestSupport {

	private static final LocalDate TODAY = LocalDate.of(2026, 3, 4);

	private Long onUser;
	private Long offUser;
	private Long withdrawnUser;

	@Autowired
	RunExpiryNotificationBatchUseCase runExpiryNotificationBatchUseCase;

	@Autowired
	CleanupOldNotificationsUseCase cleanupOldNotificationsUseCase;

	@Autowired
	CreateExpirySoonNotificationUseCase createExpirySoonNotificationUseCase;

	@Autowired
	PlatformTransactionManager transactionManager;

	@BeforeEach
	void setUp() {
		onUser = createUser();
		offUser = createUser();
		// 알림 받기 설정을 없애기 전(PR #702 리뷰)에 끈 값이 남은 회원. 서버는 이 값을 읽지 않는다
		jdbcTemplate.update("UPDATE users SET notification_enabled = false WHERE id = ?", offUser);
		withdrawnUser = createUser();
		jdbcTemplate.update("UPDATE users SET deleted_at = now() WHERE id = ?", withdrawnUser);
	}

	@Test
	void 임박은_재료마다_기한_지남은_하루_한_건이고_예전에_끈_회원도_받고_탈퇴_회원은_제외한다() {
		createIngredient(onUser, "DAIRY_EGG", "우유", TODAY.plusDays(1));
		createIngredient(onUser, "FRUIT", "사과", TODAY);
		createIngredient(onUser, "MEAT", "지난고기", TODAY.minusDays(2));
		createIngredient(onUser, "MEAT", "어제고기", TODAY.minusDays(1));
		createIngredient(offUser, "FRUIT", "끈회원사과", TODAY);
		createIngredient(offUser, "MEAT", "끈회원만료", TODAY.minusDays(1));
		createIngredient(withdrawnUser, "FRUIT", "탈퇴회원사과", TODAY);

		runExpiryNotificationBatchUseCase.runExpiryNotificationBatch();
		awaitEventWrites();

		List<Map<String, Object>> rows = jdbcTemplate.queryForList(
				"SELECT type, message, ingredient_id FROM notifications WHERE user_id = ? ORDER BY type, id",
				onUser);
		assertThat(rows).hasSize(3);
		assertThat(rows.stream().filter(r -> "EXPIRY_SOON".equals(r.get("type")))).hasSize(2);
		assertThat(rows.stream().filter(r -> "EXPIRED".equals(r.get("type")))).hasSize(1);
		assertThat(rows.stream().filter(r -> "EXPIRED".equals(r.get("type"))).findFirst().orElseThrow()
				.get("message").toString()).contains("2개");

		List<String> offTypes = jdbcTemplate.queryForList(
				"SELECT type FROM notifications WHERE user_id = ? ORDER BY type", String.class, offUser);
		assertThat(offTypes).containsExactly("EXPIRED", "EXPIRY_SOON");

		Integer withdrawnCount = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM notifications WHERE user_id = ?", Integer.class, withdrawnUser);
		assertThat(withdrawnCount).isZero();

		Integer sent = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'notification_sent' AND user_id = ?",
				Integer.class, onUser);
		assertThat(sent).isEqualTo(3);

		Integer expiredEvents = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'ingredient_expired' AND user_id = ?",
				Integer.class, onUser);
		assertThat(expiredEvents).isEqualTo(1);
	}

	@Test
	void 같은_날_두_번_돌아도_알림과_이벤트가_늘지_않는다() {
		createIngredient(onUser, "FRUIT", "사과", TODAY.plusDays(2));
		createIngredient(onUser, "MEAT", "어제고기", TODAY.minusDays(1));

		runExpiryNotificationBatchUseCase.runExpiryNotificationBatch();
		awaitEventWrites();
		runExpiryNotificationBatchUseCase.runExpiryNotificationBatch();
		awaitEventWrites();

		Integer notifications = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM notifications WHERE user_id = ?", Integer.class, onUser);
		assertThat(notifications).isEqualTo(2);

		Integer sent = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'notification_sent' AND user_id = ?",
				Integer.class, onUser);
		assertThat(sent).isEqualTo(2);

		Integer expiredEvents = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'ingredient_expired' AND user_id = ?",
				Integer.class, onUser);
		assertThat(expiredEvents).isEqualTo(1);
	}

	// #696: 기한 지남도 고유 충돌을 예외로 올리지 않고, 다른 회원 알림은 이어 간다
	@Test
	void 기한_지남_알림이_다른_서버에_먼저_들어가도_나머지_회원_알림은_저장한다() {
		Long otherUser = createUser();
		createIngredient(onUser, "MEAT", "어제고기A", TODAY.minusDays(1));
		createIngredient(otherUser, "MEAT", "어제고기B", TODAY.minusDays(1));

		TransactionTemplate otherServer = new TransactionTemplate(transactionManager);
		otherServer.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		AtomicBoolean raced = new AtomicBoolean();
		doAnswer(invocation -> {
			Object exists = invocation.callRealMethod();
			if (raced.compareAndSet(false, true)) {
				// 배치가 "오늘 기한 지남 없음"을 읽은 직후, 다른 서버가 같은 회원 알림을 먼저 커밋한다
				otherServer.executeWithoutResult(status -> jdbcTemplate.update(
						"INSERT INTO notifications (user_id, type, message, created_at) VALUES (?, 'EXPIRED', '먼저', ?)",
						onUser, TODAY.atTime(9, 0)));
			}
			return exists;
		}).when(loadNotificationPort).existsExpiredOnDate(eq(onUser), any());

		runExpiryNotificationBatchUseCase.runExpiryNotificationBatch();
		awaitEventWrites();

		assertThat(raced).isTrue();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = 'EXPIRED'", Integer.class, onUser))
				.isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT message FROM notifications WHERE user_id = ? AND type = 'EXPIRED'", String.class, onUser))
				.isEqualTo("먼저");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = 'EXPIRED'", Integer.class, otherUser))
				.isEqualTo(1);
		assertThat(countSent(onUser, "expired")).isZero();
		assertThat(countSent(otherUser, "expired")).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'ingredient_expired' AND user_id = ?",
				Integer.class, onUser)).isZero();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'ingredient_expired' AND user_id = ?",
				Integer.class, otherUser)).isEqualTo(1);
	}

	// #631: 배치는 트랜잭션 하나다. 확인과 저장 사이에 저장 직후 알림이 같은 재료를 먼저 커밋해도 그 재료만 건너뛰어야 한다
	@Test
	void 배치가_확인한_직후_저장_직후_알림이_먼저_커밋되어도_그_재료만_건너뛰고_나머지_알림은_저장한다() {
		Long otherUser = createUser();
		Long milk = createIngredient(onUser, "DAIRY_EGG", "우유", TODAY.plusDays(1));
		Long apple = createIngredient(onUser, "FRUIT", "사과", TODAY);
		createIngredient(otherUser, "MEAT", "어제고기", TODAY.minusDays(1));

		TransactionTemplate otherRequest = new TransactionTemplate(transactionManager);
		otherRequest.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		AtomicBoolean raced = new AtomicBoolean();
		doAnswer(invocation -> {
			Object exists = invocation.callRealMethod();
			if (raced.compareAndSet(false, true)) {
				// 배치가 "오늘 알림 없음"을 읽은 직후, 우유 기한을 바꾼 요청이 커밋되고 즉시 알림도 커밋된다
				otherRequest.executeWithoutResult(status -> createExpirySoonNotificationUseCase.notifyExpirySoonAfterCommit(
						List.of(new ExpiringIngredient(onUser, milk, "우유", TODAY.plusDays(1))), false));
			}
			return exists;
		}).when(loadNotificationPort).existsExpirySoonOnDate(eq(onUser), eq(milk), any());

		runExpiryNotificationBatchUseCase.runExpiryNotificationBatch();
		awaitEventWrites();

		assertThat(raced).isTrue();
		List<Map<String, Object>> soon = jdbcTemplate.queryForList(
				"SELECT ingredient_id FROM notifications WHERE user_id = ? AND type = 'EXPIRY_SOON'", onUser);
		assertThat(soon).extracting(row -> ((Number) row.get("ingredient_id")).longValue())
				.containsExactlyInAnyOrder(milk, apple);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = 'EXPIRED'", Integer.class, otherUser))
				.isEqualTo(1);

		// E66은 실제로 저장된 알림마다 한 건: 우유는 즉시 알림 쪽 1건, 사과는 배치 1건, 다른 회원의 기한 지남 1건
		assertThat(countSent(onUser, "expiry_soon")).isEqualTo(2);
		assertThat(countSent(otherUser, "expired")).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'ingredient_expired' AND user_id = ?",
				Integer.class, otherUser)).isEqualTo(1);
	}

	private Integer countSent(Long userId, String notificationType) {
		return jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'notification_sent' AND user_id = ?"
						+ " AND properties ->> 'notification_type' = ?",
				Integer.class, userId, notificationType);
	}

	@Test
	void 알림_이벤트_속성은_명세대로_들어가고_명세에_없는_속성은_없다() {
		createIngredient(onUser, "DAIRY_EGG", "우유", TODAY.plusDays(1));
		createIngredient(onUser, "FRUIT", "임박사과", TODAY);
		createIngredient(onUser, "MEAT", "그저께고기", TODAY.minusDays(2));
		createIngredient(onUser, "MEAT", "어제고기", TODAY.minusDays(1), 3000L);
		createIngredient(onUser, "FRUIT", "어제사과", TODAY.minusDays(1));

		runExpiryNotificationBatchUseCase.runExpiryNotificationBatch();
		awaitEventWrites();

		// 임박은 재료마다 한 건, 기한 지남은 하루 한 건(batch_count = 기한 지난 재료 전체 개수)
		List<Map<String, Object>> sent = jdbcTemplate.queryForList("""
				SELECT properties ->> 'notification_type' AS notification_type,
				       properties ->> 'batch_count' AS batch_count
				FROM events
				WHERE event_name = 'notification_sent' AND user_id = ?
				ORDER BY notification_type
				""", onUser);
		assertThat(sent)
				.extracting(row -> row.get("notification_type"), row -> row.get("batch_count"))
				.containsExactly(
						tuple("expired", "3"),
						tuple("expiry_soon", "1"),
						tuple("expiry_soon", "1"));

		// 타입은 명세대로: batch_count는 number, has_price는 boolean
		Integer badBatchType = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'notification_sent' AND user_id = ?"
						+ " AND jsonb_typeof(properties -> 'batch_count') <> 'number'",
				Integer.class, onUser);
		assertThat(badBatchType).isZero();
		Integer badPriceType = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'ingredient_expired' AND user_id = ?"
						+ " AND jsonb_typeof(properties -> 'has_price') <> 'boolean'",
				Integer.class, onUser);
		assertThat(badPriceType).isZero();

		List<Map<String, Object>> expired = jdbcTemplate.queryForList("""
				SELECT properties ->> 'category_code' AS category_code,
				       properties ->> 'has_price' AS has_price
				FROM events
				WHERE event_name = 'ingredient_expired' AND user_id = ?
				ORDER BY category_code
				""", onUser);
		assertThat(expired)
				.extracting(row -> row.get("category_code"), row -> row.get("has_price"))
				.containsExactly(tuple("FRUIT", "false"), tuple("MEAT", "true"));

		assertThat(propertyKeys("notification_sent"))
				.containsExactlyInAnyOrder("notification_type", "batch_count");
		assertThat(propertyKeys("ingredient_expired"))
				.containsExactlyInAnyOrder("category_code", "has_price");
	}

	private List<String> propertyKeys(String eventName) {
		return jdbcTemplate.queryForList(
				"SELECT DISTINCT jsonb_object_keys(properties) FROM events WHERE event_name = ?",
				String.class, eventName);
	}

	@Test
	void 삼십일_지난_알림은_정리된다() {
		LocalDateTime old = TODAY.minusDays(31).atStartOfDay();
		LocalDateTime recent = TODAY.minusDays(10).atStartOfDay();
		jdbcTemplate.update("""
				INSERT INTO notifications (user_id, type, message, created_at)
				VALUES (?, 'EXPIRED', '지울것', ?), (?, 'EXPIRED', '남길것', ?)
				""", onUser, old, onUser, recent);

		int deleted = cleanupOldNotificationsUseCase.cleanupOldNotifications();
		assertThat(deleted).isEqualTo(1);

		Integer left = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM notifications WHERE user_id = ?", Integer.class, onUser);
		assertThat(left).isEqualTo(1);
		String message = jdbcTemplate.queryForObject(
				"SELECT message FROM notifications WHERE user_id = ?", String.class, onUser);
		assertThat(message).isEqualTo("남길것");
	}

	@Test
	void 임박은_D3까지_포함하고_D4는_제외한다() {
		createIngredient(onUser, "FRUIT", "D3사과", TODAY.plusDays(3));
		createIngredient(onUser, "FRUIT", "D4배", TODAY.plusDays(4));

		runExpiryNotificationBatchUseCase.runExpiryNotificationBatch();

		List<Map<String, Object>> soon = jdbcTemplate.queryForList(
				"SELECT message FROM notifications WHERE user_id = ? AND type = 'EXPIRY_SOON'",
				onUser);
		assertThat(soon).hasSize(1);
		assertThat(soon.get(0).get("message").toString()).contains("D3사과");
	}
}
