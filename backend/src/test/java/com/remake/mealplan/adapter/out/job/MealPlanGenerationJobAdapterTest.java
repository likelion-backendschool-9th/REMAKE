package com.remake.mealplan.adapter.out.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicInteger;

import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.task.TaskRejectedException;

import com.remake.mealplan.application.port.in.MealPlanGenerationJob;
import com.remake.mealplan.application.port.in.RunMealPlanGenerationUseCase;
import com.remake.support.IntegrationTestSupport;

/**
 * 작업 실행기에 넘기기와 작업 제한 타이머(#347).
 * 실행기가 작업을 받지 못하면(대기열이 가득 참) 식단표를 GENERATING에 두지 않고 바로 실패로 끝낸다.
 * 작업 제한 시각까지 끝나지 않으면(대기열에서 기다리거나 AI를 기다리는 중) 타이머가 AI_TIMEOUT으로 실패로 끝낸다.
 * 시험용 시계는 멈춰 있으므로, 제한 시각을 지금 + 몇십 ms로 넣어 타이머가 실제로 그만큼 뒤에 돌게 한다.
 */
class MealPlanGenerationJobAdapterTest extends IntegrationTestSupport {

	@Autowired
	private RunMealPlanGenerationUseCase runMealPlanGenerationUseCase;

	private MealPlanGenerationJobAdapter adapter;

	@AfterEach
	void stopTimer() {
		if (adapter != null) {
			adapter.destroy();
		}
	}

	private Long generatingPlan(Long userId) {
		LocalDateTime now = LocalDateTime.now(clock);
		return jdbcTemplate.queryForObject("""
				INSERT INTO meal_plans (user_id, start_date, meal_types, servings, status, created_at, updated_at)
				VALUES (?, ?, 'DINNER', 1, 'GENERATING', ?, ?)
				RETURNING id
				""", Long.class, userId, LocalDate.now(clock), now, now);
	}

	private MealPlanGenerationJob job(Long mealPlanId, Long userId, Duration timeLimit) {
		Instant acceptedAt = Instant.now(clock);
		return new MealPlanGenerationJob(mealPlanId, userId, 5, false, acceptedAt, acceptedAt.plus(timeLimit));
	}

	private String planStatus(Long mealPlanId) {
		return jdbcTemplate.queryForObject("SELECT status FROM meal_plans WHERE id = ?", String.class, mealPlanId);
	}

	private int count(String sql, Object... args) {
		return jdbcTemplate.queryForObject(sql, Integer.class, args);
	}

	@Test
	void 접수가_커밋된_뒤_실행기가_거부하면_실패와_실패_알림을_남긴다() {
		Long userId = createUser();
		adapter = new MealPlanGenerationJobAdapter(task -> {
			throw new TaskRejectedException("대기열이 가득 참");
		}, runMealPlanGenerationUseCase, clock);

		// 운영처럼 접수 트랜잭션 안에서 저장하고 작업을 예약한다. 거부는 커밋 직후 콜백에서 일어난다.
		Long mealPlanId = transactionTemplate.execute(status -> {
			Long id = generatingPlan(userId);
			adapter.request(job(id, userId, Duration.ofSeconds(120)));
			return id;
		});

		assertThat(planStatus(mealPlanId)).isEqualTo("FAILED");
		assertThat(count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = 'MEAL_PLAN_FAILED'",
				userId)).isEqualTo(1);
	}

	@Test
	void 작업_제한_시각까지_작업이_끝나지_않으면_AI_TIMEOUT으로_실패하고_차감하지_않는다() {
		Long userId = createUser();
		Long mealPlanId = generatingPlan(userId);
		// 실행기가 작업을 받기만 하고 돌리지 않는다(대기열에서 기다리거나 AI 응답을 기다리는 중과 같다)
		adapter = new MealPlanGenerationJobAdapter(task -> {
		}, runMealPlanGenerationUseCase, clock);

		adapter.request(job(mealPlanId, userId, Duration.ofMillis(50)));

		Awaitility.await().atMost(Duration.ofSeconds(5)).until(() -> "FAILED".equals(planStatus(mealPlanId)));
		assertThat(count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = 'MEAL_PLAN_FAILED'",
				userId)).isEqualTo(1);
		assertThat(count("SELECT COUNT(*) FROM usage_logs WHERE user_id = ?", userId)).isZero();
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject("""
				SELECT properties->>'error_code' FROM events
				WHERE event_name = 'meal_plan_generate_failed' AND user_id = ?
				""", String.class, userId)).isEqualTo("AI_TIMEOUT");
	}

	@Test
	void 작업이_제한_시각_전에_끝나면_타이머는_돌지_않는다() {
		AtomicInteger timeOuts = new AtomicInteger();
		RunMealPlanGenerationUseCase finishesAtOnce = new RunMealPlanGenerationUseCase() {
			@Override
			public void run(MealPlanGenerationJob job) {
			}

			@Override
			public void abandon(MealPlanGenerationJob job) {
			}

			@Override
			public void timeOut(MealPlanGenerationJob job) {
				timeOuts.incrementAndGet();
			}
		};
		adapter = new MealPlanGenerationJobAdapter(Runnable::run, finishesAtOnce, clock);

		adapter.request(job(1L, 1L, Duration.ofMillis(50)));

		// 제한 시각(50ms)을 넉넉히 지나도록 지켜본다
		Awaitility.await().during(Duration.ofMillis(300)).atMost(Duration.ofSeconds(1))
				.until(() -> timeOuts.get() == 0);
	}
}
