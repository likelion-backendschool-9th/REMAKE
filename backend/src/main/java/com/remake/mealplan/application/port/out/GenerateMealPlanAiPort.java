package com.remake.mealplan.application.port.out;

import java.util.List;

/** 식단표 칸 레시피를 AI로 만든다. 레시피 생성(04)과 포트를 따로 둔다(한 번에 여러 칸, #75). */
public interface GenerateMealPlanAiPort {

	/**
	 * 요청한 칸들의 레시피를 만든다. 일부 칸이 빠지거나 요청하지 않은 칸이 섞여 와도 된다(일수 자르기에서 거른다).
	 * 실패하면 BusinessException(AI_UPSTREAM_ERROR, AI_TIMEOUT, AI_INVALID_RESPONSE)을 던진다.
	 * 과부하(503)·분당 한도 초과(429)는 MealPlanAiBusyException으로 던져 서버 작업이 쉬었다가 더 부르게 한다.
	 */
	List<GeneratedMealSlot> generate(MealPlanAiRequest request);

	/**
	 * 짧게 나온 식단표를 다시 만들 때 쓴다(#511). 요청은 generate와 같지만 호출 한 번이 최대 35초(연결 5초 + 읽기 30초)로 짧고,
	 * 과부하(503)·분당 한도 초과(429)도 AI_UPSTREAM_ERROR로 던진다(쉬며 다시 부르지 않는다).
	 * 다시 만들기가 작업 제한 시각(접수 + 120초)을 넘겨 이미 만든 처음 결과까지 잃지 않게 하려는 것이다.
	 */
	List<GeneratedMealSlot> generateOnce(MealPlanAiRequest request);
}
