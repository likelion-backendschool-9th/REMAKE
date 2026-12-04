package com.remake.mealplan.domain;

import java.util.List;
import java.util.Objects;

/**
 * 일수 자르기 결과.
 *
 * @param generatedDays 시작일부터 만든 일수. 0이면 하루도 못 만든 것(MEAL_PLAN_NO_INGREDIENTS)
 * @param shortages     남긴 날의 칸에서 냉장고에 없는 재료(장바구니에 담을 것). 칸마다 따로, 합치지 않는다
 * @param slots         남긴 날의 칸(날짜·끼니 순). 재료의 냉장고 id는 장부가 실제로 배정한 줄이다(같은 이름 다른 줄로 넘긴 경우 그 줄)
 * @param stop          자르기가 어디서 왜 멈췄는지
 * @param stopDetail    멈춘 날·끼니와 막힌 냉장고 재료(id·필요량·남은 양) 설명. 로그용, 다 만들었으면 빈 문자열
 */
public record TrimResult(int generatedDays, List<Shortage> shortages, List<PlannedSlot> slots, Stop stop,
		String stopDetail) {

	public TrimResult {
		if (generatedDays < 0) {
			throw new IllegalArgumentException("만든 일수는 0 이상이어야 합니다.");
		}
		shortages = List.copyOf(shortages);
		slots = List.copyOf(slots);
		Objects.requireNonNull(stop, "stop");
		Objects.requireNonNull(stopDetail, "stopDetail");
	}

	public boolean hasNoDays() {
		return generatedDays == 0;
	}

	/** 장부(냉장고 재료 남은 양)가 모자라 잘렸는지. AI가 직접 못 만듦으로 보낸 경우와 나눈다. */
	public boolean stoppedByStock() {
		return stop == Stop.OUT_OF_STOCK;
	}

	/** 장바구니에 담을 재료 한 줄과 그 재료를 쓰는 칸. */
	public record Shortage(MealSlotKey slot, SlotIngredient ingredient) {
	}

	/** 자르기가 멈춘 이유. */
	public enum Stop {
		/** 요청한 날을 모두 만들었다 */
		COMPLETE,
		/** 그날 칸이 없다(AI가 "못 만듦"으로 보낸 칸). 형식 검사를 통과했으므로 빠진 칸은 이것뿐이다 */
		SKIPPED_BY_AI,
		/** 그날 칸은 다 있지만 장부 안에서 재료를 배정할 수 없다(레시피가 남은 양보다 많이 씀) */
		OUT_OF_STOCK
	}
}
