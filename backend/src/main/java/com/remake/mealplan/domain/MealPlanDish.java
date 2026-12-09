package com.remake.mealplan.domain;

import java.util.List;
import java.util.Set;

/**
 * 식단표 요리 후보 하나(#707). 요리 목록(resources/mealplan/dishes.json)의 요리이거나, 공유 레시피를 요리 모양으로 바꾼 것이다
 * (SharedDishEstimator). 서버가 이 후보들 가운데 칸마다 하나를 고른다(MealPlanDishSelector).
 *
 * @param key        후보를 가리키는 값. 요리 목록은 번호(B1-1, E1-13), 공유 레시피는 "S-" + 원본 레시피 id. 같은 요리 비교에는 쓰지 않는다
 * @param name       요리 이름. 칸 레시피 제목이 된다. 같은 요리 이름 거르기에 쓴다
 * @param code       공통 유형 코드(R01 등). 첫 글자가 묶음. 반복 감점의 비슷함과 다이어트의 전·튀김 제외(M06·M07)에 쓴다
 * @param minutes    조리 시간(분). 칸 조리 시간이 되고(AI가 바꾸지 않음), 간편 조건과 점수 T에 쓴다
 * @param meals      나올 수 있는 끼니
 * @param required   필수 재료(없으면 못 만듦). 쌀·계란·기본 양념은 냉장고에 없어도 된다(계란 알레르기면 계란은 예외 아님)
 * @param side       곁재료. 냉장고에 없거나 모자라면 살 재료로 장바구니에 담는다
 * @param protein    필수 재료에 100g당 단백질 10g 이상 재료가 있는지(고단백 조건). 곁재료는 알레르기로 빠질 수 있고 양도 절반이라
 *                   세지 않는다
 * @param vegetables 채소 수(다이어트 조건, 점수 V)
 * @param group      요리 목록의 유형 번호(B2 = 죽 → 쌀 1인분 40g). 공유 레시피는 null
 * @param source     출처
 * @param saveCount  공유 레시피의 저장 수(점수 가점). 요리 목록은 0
 */
public record MealPlanDish(String key, String name, String code, int minutes, Set<MealType> meals,
		List<String> required, List<String> side, boolean protein, int vegetables, String group, Source source,
		int saveCount) {

	/** 죽 유형(쌀 1인분 40g). */
	public static final String PORRIDGE_GROUP = "B2";

	public enum Source {
		/** 요리 목록 */
		CATALOG,
		/** 공유 레시피(#576) */
		SHARED
	}

	public MealPlanDish {
		if (key == null || key.isBlank() || name == null || name.isBlank() || code == null || code.isBlank()) {
			throw new IllegalArgumentException("요리 key·이름·유형 코드가 필요합니다.");
		}
		if (minutes < 1) {
			throw new IllegalArgumentException("조리 시간은 1분 이상이어야 합니다.");
		}
		if (meals == null || meals.isEmpty() || required == null || required.isEmpty() || source == null) {
			throw new IllegalArgumentException("끼니·필수 재료·출처가 필요합니다.");
		}
		meals = Set.copyOf(meals);
		required = List.copyOf(required);
		side = side == null ? List.of() : List.copyOf(side);
	}

	/** 요리 목록의 요리. */
	public static MealPlanDish catalog(String key, String name, String code, int minutes, Set<MealType> meals,
			List<String> required, List<String> side, boolean protein, int vegetables, String group) {
		return new MealPlanDish(key, name, code, minutes, meals, required, side, protein, vegetables, group,
				Source.CATALOG, 0);
	}

	/** 묶음 글자(R 밥 요리, N 면 …). */
	public char family() {
		return code.charAt(0);
	}

	public boolean isPorridge() {
		return PORRIDGE_GROUP.equals(group);
	}
}
