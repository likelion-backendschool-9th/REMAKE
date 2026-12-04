package com.remake.mealplan.application.port.out;

/** 식단표 생성 작업 대기열 상태. 짧은 식단표 다시 만들기(#511)가 다른 회원 작업을 늦추지 않게 확인한다. */
public interface MealPlanJobQueuePort {

	/** 실행기 대기열에서 아직 시작하지 못하고 기다리는 작업이 있는지. */
	boolean hasWaitingJobs();
}
