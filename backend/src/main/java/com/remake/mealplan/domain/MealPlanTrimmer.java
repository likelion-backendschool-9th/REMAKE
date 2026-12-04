package com.remake.mealplan.domain;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.remake.mealplan.domain.TrimResult.Shortage;
import com.remake.mealplan.domain.TrimResult.Stop;

/**
 * AI가 만든 칸들을 냉장고 재료 양에 맞춰 자른다(domain-rules 5장 "만들 수 있는 일수까지만").
 *
 * <p>시작일부터 하루씩 본다. 그날 채울 칸이 모두 있고 모두 장부 안에서 배정되면 그날을 확정한다.
 * 칸 하나라도 없거나 배정할 수 없으면 그날부터 멈춘다(뒤 날이 되더라도 건너뛰지 않는다).
 * 장부는 AI에 보낸 재료 양과 같은 기준이다(덮어써서 지울 칸은 처음부터 빠져 있음, {@link StockLedger}).
 * 연결된 냉장고 줄이 모자라면 장부가 같은 이름 다른 줄로 넘기고, 결과의 칸(TrimResult.slots)에 바뀐 id를 담는다.
 * 요청하지 않은 칸은 무시한다(형식 검사에서 거른다).
 */
public final class MealPlanTrimmer {

	private MealPlanTrimmer() {
	}

	public static TrimResult trim(MealSchedule schedule, List<PlannedSlot> generated, StockLedger ledger) {
		Map<MealSlotKey, PlannedSlot> byKey = generated.stream()
				.collect(Collectors.toMap(PlannedSlot::key, Function.identity(), (first, second) -> first));
		StockLedger current = ledger;
		int days = 0;
		List<Shortage> shortages = new ArrayList<>();
		List<PlannedSlot> kept = new ArrayList<>();
		for (LocalDate date : schedule.dates()) {
			Optional<List<PlannedSlot>> slots = slotsOn(date, schedule.mealTypesOn(date), byKey);
			if (slots.isEmpty()) {
				return new TrimResult(days, shortages, kept, Stop.SKIPPED_BY_AI,
						date + " 빠진 끼니 " + missingMealTypes(date, schedule.mealTypesOn(date), byKey));
			}
			Optional<StockLedger.DayReservation> next = current.reserveDay(slots.get());
			if (next.isEmpty()) {
				return new TrimResult(days, shortages, kept, Stop.OUT_OF_STOCK, current.explainDay(slots.get()));
			}
			current = next.get().ledger();
			days++;
			kept.addAll(next.get().slots());
			next.get().slots().forEach(slot -> addShortages(slot, shortages));
		}
		return new TrimResult(days, shortages, kept, Stop.COMPLETE, "");
	}

	/** 그날 칸이 없는 끼니들(로그용). */
	private static List<MealType> missingMealTypes(LocalDate date, Set<MealType> mealTypes,
			Map<MealSlotKey, PlannedSlot> byKey) {
		return mealTypes.stream().filter(mealType -> !byKey.containsKey(new MealSlotKey(date, mealType))).toList();
	}

	/** 그날 채울 끼니의 칸들(끼니 순). 하나라도 없으면 비어 있다. */
	private static Optional<List<PlannedSlot>> slotsOn(LocalDate date, Set<MealType> mealTypes,
			Map<MealSlotKey, PlannedSlot> byKey) {
		List<PlannedSlot> slots = new ArrayList<>();
		for (MealType mealType : mealTypes) {
			PlannedSlot slot = byKey.get(new MealSlotKey(date, mealType));
			if (slot == null) {
				return Optional.empty();
			}
			slots.add(slot);
		}
		return Optional.of(slots);
	}

	/** 남긴 날의 냉장고에 없는 재료(장바구니 대상). 양이 없는 줄(약간·꼬집)과 물은 뺀다. */
	private static void addShortages(PlannedSlot slot, List<Shortage> shortages) {
		for (SlotIngredient ingredient : slot.ingredients()) {
			if (ingredient.isShortage()) {
				shortages.add(new Shortage(slot.key(), ingredient));
			}
		}
	}
}
