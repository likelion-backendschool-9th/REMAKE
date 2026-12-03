package com.remake.global.config;

import java.util.concurrent.Executor;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * 이벤트 적재 등 요청을 막지 않는 비동기 작업용 실행기.
 * 테스트는 이 빈을 그대로 쓰고, 종료 전 대기만 IntegrationTestSupport에서 한다(SyncTaskExecutor로 바꾸지 않는다).
 */
@Configuration
@EnableAsync
public class AsyncConfig {

	public static final String EVENT_TASK_EXECUTOR = "eventTaskExecutor";
	public static final String MEAL_PLAN_TASK_EXECUTOR = "mealPlanTaskExecutor";

	/**
	 * 식단표 생성 서버 작업(API 38이 202로 답한 뒤 AI 호출·저장). 작업 하나가 AI를 기다리며 수십 초 걸리므로 이벤트와 나눈다.
	 * 동시에 도는 작업은 3개다. 스레드 3개가 바쁘면 새 작업은 대기열(50)에서 기다린다. 회원당 생성 중인 식단표는 하나라
	 * 대기열 50 = 기다리는 회원 수다. ThreadPoolTaskExecutor는 대기열이 가득 찬 뒤에야 스레드를 최대 수까지 늘리므로
	 * 최대 수를 더 크게 두어도 평소에는 쓰이지 않는다. 그래서 기본 수와 최대 수를 같게 둔다.
	 * 스레드와 대기열이 모두 차면(53개) MealPlanGenerationJobAdapter가 그 식단표를 바로 실패로 끝낸다.
	 * 작업 제한(접수 + 120초, #347)은 대기열에서 기다린 시간도 센다. 실제 Gemini로 작업 하나가 17~24초라(#436 측정),
	 * 동시 3개면 한꺼번에 접수된 약 15명까지 120초 안에 끝난다(2개일 때는 10~12명).
	 * 짧은 식단표 다시 만들기(#511)는 작업 하나를 최대 35초(호출 한 번) 늘리지만, 대기열에 기다리는 작업이 있으면 하지 않는다.
	 * 그래서 한꺼번에 몰릴 때의 위 인원은 그대로이고, 다시 만들기는 기다리는 회원이 없을 때만 한다.
	 * 4개 이상으로 늘리지 않는 이유: Gemini 무료 한도는 프로젝트 단위 분당 15회이고 레시피 생성·영수증 판독·칸 교체와 같은 키를 쓴다.
	 * 동시 3개면 식단표가 분당 약 9회를 쓴다. 스레드 하나는 호출을 한 번에 하나씩만 하므로 다시 만들기가 있어도 이 상한은 늘지 않는다.
	 * 더 늘리면 429가 나고, 거절된 요청도 한도에 세며 재시도하므로 실패가 오히려 는다.
	 * 배포로 앱이 멈출 때 도는 작업을 25초까지 기다린다(컨테이너 stop_grace_period 70초 안). 그래도 끊긴 작업은 GENERATING으로 남는다
	 * (다시 만드는 중이던 작업도 같다. 끊긴 작업 정리가 10분 뒤 실패로 끝낸다).
	 */
	@Bean(name = MEAL_PLAN_TASK_EXECUTOR)
	public Executor mealPlanTaskExecutor() {
		ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
		executor.setCorePoolSize(3);
		executor.setMaxPoolSize(3);
		executor.setQueueCapacity(50);
		executor.setThreadNamePrefix("meal-plan-");
		executor.setWaitForTasksToCompleteOnShutdown(true);
		executor.setAwaitTerminationSeconds(25);
		executor.initialize();
		return executor;
	}

	@Bean(name = EVENT_TASK_EXECUTOR)
	public Executor eventTaskExecutor() {
		ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
		executor.setCorePoolSize(2);
		executor.setMaxPoolSize(4);
		executor.setQueueCapacity(500);
		executor.setThreadNamePrefix("event-");
		executor.initialize();
		return executor;
	}
}
