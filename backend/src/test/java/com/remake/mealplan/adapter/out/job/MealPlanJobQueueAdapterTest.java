package com.remake.mealplan.adapter.out.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

class MealPlanJobQueueAdapterTest {

	private ThreadPoolTaskExecutor executor;
	private MealPlanJobQueueAdapter adapter;

	@BeforeEach
	void setUp() {
		executor = new ThreadPoolTaskExecutor();
		executor.setCorePoolSize(1);
		executor.setMaxPoolSize(1);
		executor.setQueueCapacity(5);
		executor.initialize();
		adapter = new MealPlanJobQueueAdapter(executor);
	}

	@AfterEach
	void tearDown() {
		executor.shutdown();
	}

	@Test
	void 스레드가_모두_바빠_대기열에_작업이_있으면_기다리는_작업이_있다() throws InterruptedException {
		CountDownLatch release = new CountDownLatch(1);
		CountDownLatch started = new CountDownLatch(1);
		executor.execute(() -> {
			started.countDown();
			await(release);
		});
		assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
		assertThat(adapter.hasWaitingJobs()).as("도는 작업만 있으면 기다리는 작업은 없다").isFalse();

		executor.execute(() -> {
		});
		assertThat(adapter.hasWaitingJobs()).isTrue();

		release.countDown();
		Awaitility.await().atMost(Duration.ofSeconds(5)).until(() -> !adapter.hasWaitingJobs());
	}

	private static void await(CountDownLatch latch) {
		try {
			latch.await(5, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
