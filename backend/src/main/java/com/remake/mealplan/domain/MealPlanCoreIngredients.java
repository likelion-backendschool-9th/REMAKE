package com.remake.mealplan.domain;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.remake.ingredient.domain.IngredientCategoryCode;

/**
 * 끼니 재료 수(#556, 12-04 사용자 결정). 식단표 칸은 아침을 포함해 양념·물과 쌀·면·빵을 빼고 재료를 {@link #MIN}가지 이상 쓴다.
 * <p>
 * 12-04 실측: 지시문에 "되도록 3가지(아침 2가지)"만 두니 주재료가 떨어진 뒤 "감자국(감자 1개)"·"애호박볶음(애호박 1개)"처럼
 * 3인분인데 재료 하나뿐인 끼니로 일수를 채웠다. 그래서 서버가 세어, 못 채운 칸은 생성에서 못 만든 칸으로 보고 그날부터 자르고
 * 칸 교체(42)에서는 형식 오류로 보고 다시 부른다. 곁재료가 냉장고에 없으면 사야 할 재료로 채운다(장바구니). 냉장고에 있지만
 * 모자란 재료는 지금처럼 사게 하지 않는다(#78).
 * <p>
 * 세지 않는 재료: 물, 양념(SEASONING), 쌀·면·빵(GRAIN 또는 이름), 양이 없는 줄(약간·꼬집). 카테고리는 냉장고 재료면 냉장고의
 * 것, 사야 할 재료면 AI가 고른 것을 본다. 같은 이름은 한 번만 센다. 지시문은 양념이 아닌 재료를 "대파 0.2단, 마늘 2개"처럼
 * 수량으로 쓰게 한다.
 */
public final class MealPlanCoreIngredients {

	/** 한 끼 재료 수(양념·물과 쌀·면·빵 빼고, 이상). 아침도 같다. */
	public static final int MIN = 3;

	/** 카테고리가 없거나 GRAIN이 아닐 때 이름으로 알아보는 쌀·면·빵(재료 사전의 "빵"은 ETC). */
	private static final List<String> STAPLE_WORDS = List.of("쌀", "밥", "빵", "국수", "파스타", "스파게티", "우동", "라면", "소면",
			"당면");

	private MealPlanCoreIngredients() {
	}

	/** 칸이 재료 수 기준을 지키는지. */
	public static boolean meets(List<SlotIngredient> ingredients, Map<Long, FridgeStock> fridgeById) {
		return count(ingredients, fridgeById) >= MIN;
	}

	/** 양념·물과 쌀·면·빵을 뺀 재료 가짓수(같은 이름은 한 번). */
	static int count(List<SlotIngredient> ingredients, Map<Long, FridgeStock> fridgeById) {
		Set<String> names = new HashSet<>();
		for (SlotIngredient ingredient : ingredients) {
			String name = ingredient.name() == null ? "" : ingredient.name().strip();
			// 양이 없는 줄(약간·꼬집)은 세지 않는다: "감자 1개 + 대파 약간 + 마늘 약간"으로 숫자만 채우지 않게(12-04 사용자 결정)
			if (name.isEmpty() || name.equals(SlotIngredient.WATER) || !ingredient.isMeasured()) {
				continue;
			}
			FridgeStock stock = ingredient.fridgeIngredientId() == null ? null
					: fridgeById.get(ingredient.fridgeIngredientId());
			IngredientCategoryCode category = stock != null ? stock.categoryCode() : ingredient.categoryCode();
			if (category == IngredientCategoryCode.SEASONING || isStaple(name, category)) {
				continue;
			}
			names.add(name);
		}
		return names.size();
	}

	private static boolean isStaple(String name, IngredientCategoryCode category) {
		return category == IngredientCategoryCode.GRAIN || name.endsWith("면")
				|| STAPLE_WORDS.stream().anyMatch(name::contains);
	}
}
