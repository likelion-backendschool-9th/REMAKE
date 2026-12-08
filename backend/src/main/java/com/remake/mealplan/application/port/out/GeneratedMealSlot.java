package com.remake.mealplan.application.port.out;

import java.time.LocalDate;
import java.util.List;

import com.remake.mealplan.domain.MealSlotKey;
import com.remake.mealplan.domain.MealType;
import com.remake.mealplan.domain.SlotIngredient;

/**
 * 저장할 식단표 칸 하나와 그 레시피(#707). 서버가 고른 요리(제목·조리 시간·재료·양)에 조리법 AI가 쓴 팁·단계를 합친 것이다
 * (MealPlanComposer.assemble). 인분은 식단표의 인원을 쓴다.
 *
 * @param cookMinutes 요리 목록(공유 레시피는 그 레시피)의 조리 시간
 * @param ingredients 화면 순서. 냉장고 재료는 fridgeIngredientId가 있다
 * @param steps       조리 순서
 */
public record GeneratedMealSlot(LocalDate date, MealType mealType, String title, int cookMinutes, String tips,
		List<SlotIngredient> ingredients, List<String> steps) {

	public GeneratedMealSlot {
		ingredients = ingredients == null ? List.of() : List.copyOf(ingredients);
		steps = steps == null ? List.of() : List.copyOf(steps);
	}

	/** 재료만 바꾼 칸. */
	public GeneratedMealSlot withIngredients(List<SlotIngredient> newIngredients) {
		return new GeneratedMealSlot(date, mealType, title, cookMinutes, tips, newIngredients, steps);
	}

	public MealSlotKey key() {
		return new MealSlotKey(date, mealType);
	}
}
