package com.remake.mealplan.application.service;

import java.util.List;
import java.util.function.UnaryOperator;

import com.remake.cart.application.port.in.CartAdditionCommand;
import com.remake.mealplan.application.port.out.GeneratedMealSlot;
import com.remake.mealplan.domain.SlotIngredient;

import lombok.extern.slf4j.Slf4j;

/**
 * 칸 레시피의 부족 재료를 장바구니 담기 명령으로 바꾼다(#91). 식단표 생성(API 38)과 칸 교체(API 42)가 같은 기준을 쓴다.
 * <ul>
 * <li>부족 재료 = 냉장고 재료와 연결되지 않은 재료 중 양을 셀 수 있고 물이 아닌 것(SlotIngredient.isShortage, 일수 자르기와 같은 기준)</li>
 * <li>카테고리를 정하지 못한 재료와 장바구니 이름 길이(50자)를 넘는 재료는 담지 않는다. 담기가 INVALID_INPUT으로
 * 거절해 식단표 저장 전체가 실패하지 않게 하려는 것이다(레시피 저장 #76과 같은 처리)</li>
 * <li>같은 이름의 냉장고 재료가 있어도 냉장고와 연결되지 않은 줄(살 재료)이면 담는다(#707 E1). 식단표 구조2에서는 서버가 재료를
 * 장부로 배정해, 냉장고에 없거나 모자라거나 그 냉장고 단위로 양을 계산할 수 없는 재료만 살 재료로 남기기 때문이다</li>
 * <li>원본 recipeId와 그 칸 id를 넣는다. 칸 id는 처음 담은 출처로만 남는다(#57)</li>
 * </ul>
 */
@Slf4j
final class MealPlanCartItems {

	/** cart_items.name 길이(장바구니 담기가 50자를 넘는 이름을 거절한다) */
	static final int CART_NAME_MAX_LENGTH = 50;

	private MealPlanCartItems() {
	}

	/**
	 * @param toCart 담기 전에 줄을 바꾸는 것(부피 단위 양념을 사전 단위 g으로, MealPlanComposer.Kit.cartLine). 레시피 줄은 바꾸지 않는다
	 */
	static List<CartAdditionCommand> shortages(GeneratedMealSlot slot, Long recipeId, Long slotId,
			UnaryOperator<SlotIngredient> toCart) {
		List<SlotIngredient> shortages = slot.ingredients().stream()
				.filter(SlotIngredient::isShortage)
				.map(toCart)
				.toList();
		List<CartAdditionCommand> commands = shortages.stream()
				.filter(ingredient -> ingredient.categoryCode() != null)
				.filter(ingredient -> ingredient.name().strip().length() <= CART_NAME_MAX_LENGTH)
				.map(ingredient -> new CartAdditionCommand(recipeId, slotId, ingredient.name(), ingredient.amount(),
						ingredient.unit(), ingredient.categoryCode()))
				.toList();
		if (commands.size() < shortages.size()) {
			// 재료 이름은 남기지 않는다(개수만)
			log.info("장바구니에 담지 못한 부족 재료 slotId={} count={}", slotId, shortages.size() - commands.size());
		}
		return commands;
	}
}
