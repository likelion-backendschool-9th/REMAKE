package com.remake.mealplan.adapter.out.job;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.remake.global.config.AsyncConfig;
import com.remake.mealplan.application.port.in.MealPlanGenerationJob;
import com.remake.mealplan.application.port.in.RunMealPlanGenerationUseCase;
import com.remake.mealplan.application.port.out.RequestMealPlanGenerationPort;

/**
 * 식단표 생성 작업을 식단표 작업 실행기에 넘긴다. 접수 트랜잭션이 커밋된 뒤에 넘겨서,
 * 작업이 아직 저장되지 않은 식단표를 읽거나 롤백된 접수로 작업이 도는 일이 없게 한다.
 * 실행기가 받지 못하면(대기열이 가득 참) 식단표를 바로 실패로 끝낸다. 그대로 두면 GENERATING에 멈춰 회원이 다시 만들 수 없다.
 *
 * <p>작업 제한(#347): 넘길 때 작업 제한 시각(job.deadline())에 한 번 도는 타이머를 같이 건다. 작업이 그 전에 끝나면 타이머를 취소하고,
 * 대기열에서 기다리거나 AI 응답을 기다리는 중에 시각이 지나면 타이머가 AI_TIMEOUT으로 실패 처리한다.
 * 도는 작업을 멈추지는 않는다. 완성 저장이 식단표 행을 잠그고 GENERATING인지 다시 확인하므로 늦게 끝난 결과는 버려진다.
 * 타이머는 메모리에만 있어 앱이 멈추면 사라진다. 그때 남은 GENERATING은 끊긴 작업 정리(MealPlanAbandonedJobService, 10분)가 맡는다.
 *
 * <p>타이머 실행기를 스프링 빈(TaskScheduler)으로 두지 않는다. 빈으로 두면 @Scheduled 작업들이 기본 스케줄러 대신 이 실행기에서 돈다.
 */
@Component
class MealPlanGenerationJobAdapter implements RequestMealPlanGenerationPort, DisposableBean {

	private final Executor executor;
	private final RunMealPlanGenerationUseCase runMealPlanGenerationUseCase;
	private final Clock clock;
	private final ScheduledThreadPoolExecutor timeoutTimer;

	MealPlanGenerationJobAdapter(@Qualifier(AsyncConfig.MEAL_PLAN_TASK_EXECUTOR) Executor executor,
			RunMealPlanGenerationUseCase runMealPlanGenerationUseCase, Clock clock) {
		this.executor = executor;
		this.runMealPlanGenerationUseCase = runMealPlanGenerationUseCase;
		this.clock = clock;
		this.timeoutTimer = new ScheduledThreadPoolExecutor(1, task -> {
			Thread thread = new Thread(task, "meal-plan-timeout");
			thread.setDaemon(true);
			return thread;
		});
		// 취소한 타이머를 대기열에서 바로 뺀다. 그대로 두면 끝난 작업의 타이머가 120초 동안 쌓여 있다
		this.timeoutTimer.setRemoveOnCancelPolicy(true);
	}

	@Override
	public void request(MealPlanGenerationJob job) {
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					submit(job);
				}
			});
			return;
		}
		submit(job);
	}

	private void submit(MealPlanGenerationJob job) {
		long delayMillis = Math.max(Duration.between(clock.instant(), job.deadline()).toMillis(), 0);
		ScheduledFuture<?> timeout = timeoutTimer.schedule(() -> runMealPlanGenerationUseCase.timeOut(job),
				delayMillis, TimeUnit.MILLISECONDS);
		try {
			executor.execute(() -> {
				try {
					runMealPlanGenerationUseCase.run(job);
				} finally {
					timeout.cancel(false);
				}
			});
		} catch (TaskRejectedException e) {
			timeout.cancel(false);
			runMealPlanGenerationUseCase.abandon(job);
		}
	}

	@Override
	public void destroy() {
		timeoutTimer.shutdownNow();
	}
}
