package com.remake.mealplan.application.port.out;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;

/**
 * AI 공급자가 과부하(Gemini 503)나 분당 한도 초과(429)로 잠시 거절했다. 오류 코드는 AI_UPSTREAM_ERROR 그대로이고,
 * 서버 작업은 이 경우만 쉬는 시간을 늘려 가며 더 시도한다(11-24 실측: 503이 잦고 50초 넘게 이어지기도 했지만 잠시 뒤 성공.
 * 429는 무료 분당 한도를 OCR·레시피와 같이 쓰는 12/2 사용성 테스트 대비, 쉬는 시간 합 74초면 다음 1분으로 넘어간다).
 */
public class MealPlanAiBusyException extends BusinessException {

	public MealPlanAiBusyException() {
		super(ErrorCode.AI_UPSTREAM_ERROR);
	}
}
