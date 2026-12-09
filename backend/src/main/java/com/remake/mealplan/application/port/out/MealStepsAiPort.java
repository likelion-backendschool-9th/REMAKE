package com.remake.mealplan.application.port.out;

import java.time.LocalDate;
import java.util.List;

import com.remake.mealplan.domain.MealPurpose;
import com.remake.mealplan.domain.MealType;
import com.remake.mealplan.domain.SlotIngredient;

/**
 * 조리법 AI(#707). 서버가 고른 칸들(요리 이름·재료·양·조리 시간)의 조리 단계·팁·기본 양념 양만 AI가 쓴다.
 * 응답에서 빠진 칸이 있어도 받은 칸만 돌려준다. 빠진 칸 판단과 다시 부르기는 서비스가 한다.
 */
public interface MealStepsAiPort {

	/**
	 * 식단표 생성용(고른 칸 전체 또는 다시 부를 칸들). 생성 서버 작업의 긴 클라이언트를 쓴다.
	 * 과부하(503)·분당 한도 초과(429)는 MealPlanAiBusyException, 그 밖의 실패는 BusinessException(AI_UPSTREAM_ERROR·
	 * AI_TIMEOUT·AI_INVALID_RESPONSE)으로 던진다.
	 */
	List<MealSteps> writePlan(MealStepsRequest request);

	/**
	 * 칸 교체용(칸 하나). 사용자가 기다리므로 짧은 클라이언트를 쓴다. 과부하·분당 한도 초과도 AI_UPSTREAM_ERROR로 던진다.
	 * 응답에 그 칸이 없으면 AI_INVALID_RESPONSE다.
	 */
	MealSteps writeSlot(MealStepsRequest request);

	/**
	 * @param avoid  쓰지 말 재료 이름(알레르기 표의 말, 서버가 정한 값)
	 * @param pantry 냉장고에 있는 기본 양념의 기준 이름(MealPlanIngredientNames.BASIC_SEASONINGS 중). "가진 양념을 먼저 쓴다"에 쓴다
	 * @param seasonings AI가 더 쓸 수 있는 기본 양념(BASIC_SEASONINGS에서 알레르기에 걸리는 것을 뺀 것, 그 순서 그대로).
	 *                   지시문의 양념 목록과 응답 스키마의 양념 이름 enum을 이것으로 만든다. 걸리는 양념은 AI에 아예 알리지 않는다
	 */
	record MealStepsRequest(MealPurpose purpose, int servings, LocalDate startDate, List<Slot> slots, List<String> avoid,
			List<String> pantry, List<String> seasonings) {

		public MealStepsRequest {
			slots = List.copyOf(slots);
			avoid = List.copyOf(avoid);
			pantry = List.copyOf(pantry);
			seasonings = List.copyOf(seasonings);
		}
	}

	/**
	 * 서버가 고른 칸 하나.
	 *
	 * @param minutes     요리 목록(또는 공유 레시피)의 조리 시간. 칸 조리 시간으로 그대로 쓰고, AI에는 단계 시간 합의 상한으로 보낸다
	 * @param ingredients 쌀·계란·양념("약간") 줄 포함
	 */
	record Slot(LocalDate date, MealType mealType, String title, int minutes, List<SlotIngredient> ingredients) {

		public Slot {
			ingredients = List.copyOf(ingredients);
		}
	}

	/**
	 * AI가 쓴 칸 하나.
	 *
	 * @param tips       한두 문장(응답 스키마에서 필수)
	 * @param seasonings 조리에 쓴 기본 양념과 양(이름은 기본 양념 11가지 중, 단위는 TBSP·TSP·PINCH·TO_TASTE)
	 */
	record MealSteps(LocalDate date, MealType mealType, String tips, List<String> steps, List<SlotIngredient> seasonings) {

		public MealSteps {
			steps = List.copyOf(steps);
			seasonings = List.copyOf(seasonings);
		}
	}
}
