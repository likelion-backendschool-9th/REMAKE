package com.remake.ingredient.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 냉장고 목록 한 줄(#614). 같은 묶음 기준(IngredientGroupKey)의 원본 재료를 모은 것이다.
 * representative는 가장 먼저 등록된(id가 가장 작은) 행이고, amount는 원본 남은 양의 합, ingredientIds는 원본 id를 등록 순으로 담는다.
 * 이름·카테고리·보관 위치·단위·소비기한·D-day·상태는 묶음 안에서 모두 같아서 대표 행의 값을 쓴다.
 */
public record FridgeIngredientGroup(FridgeIngredient representative, BigDecimal amount, List<Long> ingredientIds) {

	public FridgeIngredientGroup {
		ingredientIds = List.copyOf(ingredientIds);
	}

	/**
	 * 재료 목록을 묶는다. 들어온 순서(소비기한·id 순)를 지키고, 묶음은 처음 나온 원본의 자리에 둔다.
	 * 같은 묶음은 소비기한이 같아 목록에서 붙어 나오지만, 순서와 상관없이 같은 기준이면 묶는다.
	 */
	public static List<FridgeIngredientGroup> groupAll(List<FridgeIngredient> items) {
		Map<IngredientGroupKey, List<FridgeIngredient>> groups = new LinkedHashMap<>();
		for (FridgeIngredient item : items) {
			groups.computeIfAbsent(IngredientGroupKey.of(item.ingredient()), key -> new ArrayList<>()).add(item);
		}
		return groups.values().stream().map(FridgeIngredientGroup::of).toList();
	}

	private static FridgeIngredientGroup of(List<FridgeIngredient> members) {
		List<FridgeIngredient> sorted = members.stream()
				.sorted((a, b) -> Long.compare(a.ingredient().id(), b.ingredient().id()))
				.toList();
		BigDecimal amount = sorted.stream().map(m -> m.ingredient().amount()).reduce(BigDecimal.ZERO, BigDecimal::add);
		return new FridgeIngredientGroup(sorted.get(0), amount,
				sorted.stream().map(m -> m.ingredient().id()).toList());
	}
}
