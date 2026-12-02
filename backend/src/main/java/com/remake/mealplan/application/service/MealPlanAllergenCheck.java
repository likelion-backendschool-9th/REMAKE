package com.remake.mealplan.application.service;

import java.util.List;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.mealplan.application.port.out.GeneratedMealSlot;
import com.remake.mealplan.domain.AllergenIngredients;
import com.remake.mealplan.domain.FridgeStock;
import com.remake.mealplan.domain.SlotIngredient;

import lombok.extern.slf4j.Slf4j;

/**
 * 식단표 생성(38)·칸 교체(42)의 제외 재료(알레르기) 검사(#192 MEAL-11). 재료 이름 표는 AllergenIngredients.
 * <ul>
 * <li>AI에 보낼 냉장고 재료에서 알레르기 재료를 뺀다(냉장고 재료를 1개 이상 써야 하는 검사 때문에 AI가 그쪽으로 몰리지 않게)</li>
 * <li>AI가 만든 칸의 재료 이름에 알레르기 재료가 있으면 AI_INVALID_RESPONSE로 실패시킨다. 조합 검사(F2)와 같이 생성·교체가
 * 1회 다시 부르고, 또 걸리면 실패한다(차감 없음). "못 만듦" 칸은 검사하지 않는다</li>
 * </ul>
 * 로그에는 칸 수·뺀 재료 수만 남기고 재료 이름·알레르기 코드는 남기지 않는다.
 */
@Slf4j
final class MealPlanAllergenCheck {

	private MealPlanAllergenCheck() {
	}

	/** AI에 보낼 냉장고 재료에서 알레르기 재료를 뺀다. 순서는 그대로다. */
	static List<FridgeStock> forAi(List<FridgeStock> available, AllergenIngredients allergens) {
		if (allergens.isEmpty()) {
			return available;
		}
		List<FridgeStock> result = available.stream().filter(stock -> !allergens.matches(stock.name())).toList();
		if (result.size() < available.size()) {
			log.info("식단표 AI에 보내지 않은 제외 재료 냉장고 재료 {}개", available.size() - result.size());
		}
		return result;
	}

	/** 알레르기 재료를 쓴 칸이 없으면 그대로 돌려준다. target은 로그로 찾을 대상(mealPlanId=1, slotId=2 등). */
	static List<GeneratedMealSlot> check(List<GeneratedMealSlot> slots, AllergenIngredients allergens, String target) {
		if (allergens.isEmpty()) {
			return slots;
		}
		long badSlots = slots.stream()
				.filter(slot -> !slot.skipped())
				.filter(slot -> slot.ingredients().stream().map(SlotIngredient::name).anyMatch(allergens::matches))
				.count();
		if (badSlots > 0) {
			log.warn("식단표 AI 응답 제외 재료 검사 실패: {}칸 {}", badSlots, target);
			throw new BusinessException(ErrorCode.AI_INVALID_RESPONSE);
		}
		return slots;
	}
}
