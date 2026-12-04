package com.remake.mealplan.adapter.out.job;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import com.remake.global.config.AsyncConfig;
import com.remake.mealplan.application.port.out.MealPlanJobQueuePort;

/**
 * 식단표 작업 실행기의 대기열을 본다. 작업을 넘기는 MealPlanGenerationJobAdapter와 따로 둔다:
 * 그 어댑터는 작업을 돌리는 RunMealPlanGenerationUseCase(서비스)에 기대므로, 서비스가 그 어댑터에 기대면 서로를 기다린다.
 */
@Component
class MealPlanJobQueueAdapter implements MealPlanJobQueuePort {

	private final ThreadPoolTaskExecutor executor;

	MealPlanJobQueueAdapter(@Qualifier(AsyncConfig.MEAL_PLAN_TASK_EXECUTOR) ThreadPoolTaskExecutor executor) {
		this.executor = executor;
	}

	@Override
	public boolean hasWaitingJobs() {
		return executor.getQueueSize() > 0;
	}
}
