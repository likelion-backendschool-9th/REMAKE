package com.remake.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.remake.notification.application.port.in.RunExpiryNotificationBatchUseCase;
import com.remake.support.IntegrationTestSupport;

/** #683 저장하지 않은 레시피 만료 전날 묶음 알림. */
class RecipeExpiringNotificationBatchTest extends IntegrationTestSupport {

	private static final LocalDate TODAY = LocalDate.of(2026, 3, 4);

	private Long onUser;
	private Long offUser;
	private Long withdrawnUser;

	@Autowired
	RunExpiryNotificationBatchUseCase runExpiryNotificationBatchUseCase;

	@BeforeEach
	void setUp() {
		onUser = createUser();
		offUser = createUser();
		// 알림 받기 설정을 없애기 전(PR #702 리뷰)에 끈 값이 남은 회원. 서버는 이 값을 읽지 않는다
		jdbcTemplate.update("UPDATE users SET notification_enabled = false WHERE id = ?", offUser);
		withdrawnUser = createUser();
	}

	@Test
	void 내일_빠지는_저장하지_않은_레시피가_있으면_묶음_알림을_만들고_예전에_끈_회원도_받고_탈퇴_회원은_제외한다() {
		createUnsavedRecipe(onUser, "QUICK", TODAY.minusDays(2).atTime(10, 0));
		createUnsavedRecipe(onUser, "CUSTOM", TODAY.minusDays(2).atTime(12, 0));
		createUnsavedRecipe(onUser, "MEAL_PLAN", TODAY.minusDays(2).atTime(11, 0));
		Long savedId = createUnsavedRecipe(onUser, "QUICK", TODAY.minusDays(2).atTime(9, 0));
		saveRecipe(onUser, savedId);
		createUnsavedRecipe(offUser, "QUICK", TODAY.minusDays(2).atTime(10, 0));
		createUnsavedRecipe(withdrawnUser, "QUICK", TODAY.minusDays(2).atTime(10, 0));
		jdbcTemplate.update("UPDATE users SET deleted_at = now() WHERE id = ?", withdrawnUser);
		createUnsavedRecipe(onUser, "QUICK", TODAY.minusDays(1).atTime(10, 0));

		runExpiryNotificationBatchUseCase.runExpiryNotificationBatch();
		awaitEventWrites();

		List<Map<String, Object>> rows = jdbcTemplate.queryForList(
				"SELECT type, message FROM notifications WHERE user_id = ? AND type = 'RECIPE_EXPIRING'",
				onUser);
		assertThat(rows).hasSize(1);
		assertThat(rows.getFirst().get("message").toString()).contains("2개");

		Integer offCount = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = 'RECIPE_EXPIRING'",
				Integer.class, offUser);
		assertThat(offCount).isEqualTo(1);

		Integer withdrawnCount = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = 'RECIPE_EXPIRING'",
				Integer.class, withdrawnUser);
		assertThat(withdrawnCount).isZero();

		Integer sent = jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM events
				WHERE event_name = 'notification_sent'
				  AND user_id = ?
				  AND properties->>'notification_type' = 'recipe_expiring'
				""", Integer.class, onUser);
		assertThat(sent).isEqualTo(1);
	}

	@Test
	void 같은_날_두_번_돌아도_알림이_늘지_않는다() {
		createUnsavedRecipe(onUser, "QUICK", TODAY.minusDays(2).atTime(10, 0));

		runExpiryNotificationBatchUseCase.runExpiryNotificationBatch();
		awaitEventWrites();
		runExpiryNotificationBatchUseCase.runExpiryNotificationBatch();
		awaitEventWrites();

		Integer notifications = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = 'RECIPE_EXPIRING'",
				Integer.class, onUser);
		assertThat(notifications).isEqualTo(1);

		Integer sent = jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM events
				WHERE event_name = 'notification_sent'
				  AND user_id = ?
				  AND properties->>'notification_type' = 'recipe_expiring'
				""", Integer.class, onUser);
		assertThat(sent).isEqualTo(1);
	}

	@Test
	void 내일_빠질_레시피가_없으면_알림을_만들지_않는다() {
		createUnsavedRecipe(onUser, "QUICK", TODAY.atTime(10, 0));

		runExpiryNotificationBatchUseCase.runExpiryNotificationBatch();
		awaitEventWrites();

		Integer notifications = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = 'RECIPE_EXPIRING'",
				Integer.class, onUser);
		assertThat(notifications).isZero();
	}

	private Long createUnsavedRecipe(Long userId, String source, LocalDateTime createdAt) {
		return jdbcTemplate.queryForObject("""
				INSERT INTO recipes (user_id, source, title, servings, cook_minutes, created_at)
				VALUES (?, ?, '테스트 레시피', 1, 10, ?)
				RETURNING id
				""", Long.class, userId, source, createdAt);
	}

	private void saveRecipe(Long userId, Long recipeId) {
		jdbcTemplate.update("""
				INSERT INTO saved_recipes (user_id, recipe_id, is_favorite, saved_at)
				VALUES (?, ?, false, ?)
				""", userId, recipeId, LocalDateTime.now(clock));
	}
}
