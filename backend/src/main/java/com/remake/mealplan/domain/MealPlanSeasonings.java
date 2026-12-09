package com.remake.mealplan.domain;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.remake.ingredient.domain.IngredientCategoryCode;

/**
 * 조리법 AI가 쓴 기본 양념을 칸 재료에 넣고 장부에 붙인다(#707 Q5·U1).
 * <ul>
 * <li>기본 양념 11가지만 받는다. 같은 양념이 두 번 오면 앞의 것을 쓴다.</li>
 * <li>칸 재료의 같은 양념 "약간" 줄(고르기가 넣은 것, 냉장고와 이어지지 않음)은 AI 줄로 바꾼다. AI가 쓰지 않은 양념 줄은 둔다.</li>
 * <li>AI 줄마다 이름이 맞는 냉장고 줄(이름이 같은 줄 먼저, 없으면 같은 카테고리에서 포함으로 맞는 줄, 각각 기한이 빠른 순,
 * #707 A2)에 장부로 배정해 본다. 양을 그 냉장고 단위로 바꿀 수 없거나 모자라면 연결하지 않는다(양이 있으면 장바구니에 담긴다).
 * 꼬집·약간은 기한만 본다.</li>
 * <li>이름이 제외 재료(알레르기)에 걸리는 냉장고 줄(예: 대두 → 대두식용유)에는 잇지 않고 pantry로도 세지 않는다. 고르기 link와 같은
 * 규칙(#707 B2)</li>
 * <li>날은 자르지 않는다.</li>
 * </ul>
 */
public final class MealPlanSeasonings {

	private final MealPlanIngredientNames names;

	public MealPlanSeasonings(MealPlanIngredientNames names) {
		this.names = names;
	}

	/** 양념을 넣은 칸 재료와 배정 뒤 장부. */
	public record Applied(List<SlotIngredient> ingredients, StockLedger ledger) {

		public Applied {
			ingredients = List.copyOf(ingredients);
		}
	}

	public Applied apply(LocalDate slotDate, List<SlotIngredient> ingredients, List<SlotIngredient> seasonings,
			StockLedger ledger, AllergenIngredients allergens) {
		Map<String, SlotIngredient> byName = new LinkedHashMap<>();
		for (SlotIngredient seasoning : seasonings) {
			if (names.isBasicSeasoning(seasoning.name())) {
				byName.putIfAbsent(names.canonical(seasoning.name()), seasoning);
			}
		}
		List<SlotIngredient> result = new ArrayList<>();
		for (SlotIngredient line : ingredients) {
			boolean replaced = !line.usesFridge() && !line.isMeasured() && names.isBasicSeasoning(line.name())
					&& byName.containsKey(names.canonical(line.name()));
			if (!replaced) {
				result.add(line);
			}
		}
		StockLedger current = ledger;
		List<FridgeStock> usable = usableStocks(ledger.usableOn(slotDate), allergens);
		for (Map.Entry<String, SlotIngredient> entry : byName.entrySet()) {
			SlotIngredient ai = entry.getValue();
			SlotIngredient line = new SlotIngredient(null, entry.getKey(), ai.amount(), ai.unit(),
					IngredientCategoryCode.SEASONING);
			String name = entry.getKey();
			List<FridgeStock> ordered = new ArrayList<>();
			usable.stream().filter(stock -> names.sameName(name, stock.name())).forEach(ordered::add);
			usable.stream().filter(stock -> names.contains(name, stock.name(), stock.categoryCode()))
					.forEach(ordered::add);
			for (FridgeStock stock : ordered) {
				SlotIngredient linked = line.withFridge(stock.ingredientId());
				Optional<StockLedger> next = current.reserveSlot(slotDate, List.of(linked));
				if (next.isPresent()) {
					current = next.get();
					line = linked;
					break;
				}
			}
			result.add(line);
		}
		return new Applied(result, current);
	}

	/**
	 * 냉장고에 있는 기본 양념의 기준 이름(BASIC_SEASONINGS 순서). 조리법 AI의 pantry로 보낸다("가진 양념을 먼저 쓴다").
	 * 알레르기에 걸리는 양념(예: 대두 → 간장)과 걸리는 냉장고 줄(예: 대두식용유)은 세지 않는다. 걸리는 양념이 avoid와 pantry에 같이
	 * 들어가면 지시문 3번(pantry 먼저)과 9번(avoid 안 씀)이 부딪힌다(#707 A3·B2).
	 */
	public List<String> pantry(List<FridgeStock> stocks, AllergenIngredients allergens) {
		List<FridgeStock> usable = usableStocks(stocks, allergens);
		Set<String> pantry = new LinkedHashSet<>();
		for (String seasoning : MealPlanIngredientNames.BASIC_SEASONINGS) {
			if (!allergens.matches(seasoning) && usable.stream()
					.anyMatch(stock -> names.matches(seasoning, stock.name(), stock.categoryCode()))) {
				pantry.add(seasoning);
			}
		}
		return List.copyOf(pantry);
	}

	/** 이름이 제외 재료에 걸리지 않는 냉장고 줄만(순서 그대로). */
	private static List<FridgeStock> usableStocks(List<FridgeStock> stocks, AllergenIngredients allergens) {
		return stocks.stream().filter(stock -> !allergens.matches(stock.name())).toList();
	}
}
