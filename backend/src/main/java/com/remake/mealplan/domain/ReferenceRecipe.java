package com.remake.mealplan.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 식단표 AI 요청에 참고 자료로 넣는 레시피(#576, 검색 증강 생성).
 * 다른 사용자들이 공개로 공유하고 저장한 레시피 가운데 냉장고 재료와 겹치는 것을 고른다.
 * 제목은 원본 레시피(AI가 만든 것)의 제목이라 사용자가 입력한 글이 아니다.
 *
 * @param title           원본 레시피 제목
 * @param ingredientNames 재료 이름
 */
public record ReferenceRecipe(String title, List<String> ingredientNames) {

	public ReferenceRecipe {
		ingredientNames = List.copyOf(ingredientNames);
	}

	/**
	 * 후보에서 참고 레시피를 고른다.
	 * <ol>
	 * <li>제목이나 재료에 제외 재료(알레르기)가 들어간 레시피는 뺀다. AI가 참고 레시피를 따라 쓰지 않게 하려는 것이다.</li>
	 * <li>재료 이름을 조합 검사와 같은 기준({@link MealPlanCombinationRules#keyOf})으로 맞춰 냉장고 재료와 겹치는 종류 수를 센다.
	 * 양념·물은 모든 레시피에 들어가 순위를 흐리므로 세지 않는다(keyOf가 비어 있다).</li>
	 * <li>1개 이상 겹치는 것만, 겹친 수가 많은 순으로 max개. 같으면 후보 순서(누적 저장 수 많은 순)를 지킨다.
	 * 같은 제목은 하나만 넣는다.</li>
	 * </ol>
	 */
	public static List<ReferenceRecipe> select(List<ReferenceRecipe> candidates, Collection<String> fridgeNames,
			MealPlanCombinationRules rules, AllergenIngredients allergens, int max) {
		Set<String> fridgeKeys = keys(fridgeNames, rules);
		if (fridgeKeys.isEmpty() || max <= 0) {
			return List.of();
		}
		List<Scored> scored = new ArrayList<>();
		for (ReferenceRecipe candidate : candidates) {
			if (candidate.contains(allergens)) {
				continue;
			}
			Set<String> overlap = keys(candidate.ingredientNames(), rules);
			overlap.retainAll(fridgeKeys);
			if (!overlap.isEmpty()) {
				scored.add(new Scored(candidate, overlap.size()));
			}
		}
		// List.sort는 안정 정렬이라 겹친 수가 같으면 후보 순서가 남는다
		scored.sort(Comparator.comparingInt(Scored::overlap).reversed());
		Set<String> titles = new HashSet<>();
		List<ReferenceRecipe> selected = new ArrayList<>();
		for (Scored item : scored) {
			if (selected.size() == max) {
				break;
			}
			if (titles.add(item.recipe().title().strip())) {
				selected.add(item.recipe());
			}
		}
		return List.copyOf(selected);
	}

	private boolean contains(AllergenIngredients allergens) {
		return allergens.matches(title) || ingredientNames.stream().anyMatch(allergens::matches);
	}

	private static Set<String> keys(Collection<String> names, MealPlanCombinationRules rules) {
		return names.stream()
				.map(rules::keyOf)
				.flatMap(Optional::stream)
				.collect(Collectors.toCollection(HashSet::new));
	}

	private record Scored(ReferenceRecipe recipe, int overlap) {
	}
}
