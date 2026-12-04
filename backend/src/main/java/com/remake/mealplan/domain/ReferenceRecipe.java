package com.remake.mealplan.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 식단표 AI 요청에 참고 자료로 넣는 레시피(#576, 검색 증강 생성).
 * 다른 사용자들이 공개로 공유하고 저장한 레시피 가운데 냉장고 재료와 겹치는 것을 고른다.
 * <p>
 * 원본 레시피의 재료 이름에는 공유한 회원이 냉장고에 직접 적은 이름("엄마표 김치" 등)이 그대로 남아 있을 수 있다.
 * 사용자가 입력한 글은 AI에 넣지 않으므로(AGENTS.md 제품 규칙 2), {@link #select}가 돌려주는 레시피의 재료는
 * 원문 대신 재료 사전 이름({@link MealPlanCombinationRules#keyOf})만 담는다. 제목은 원본 레시피(AI가 만든 것)의 제목이지만,
 * AI가 냉장고 재료 이름을 그대로 넣어 지은 제목("엄마표 김치" → "엄마표 김치찌개")에는 원문이 섞이므로 그런 제목은 뺀다.
 *
 * @param title           원본 레시피 제목. select 결과에서 재료 원문이 든 제목은 null(재료만 보낸다)
 * @param ingredientNames 재료 이름. 후보는 원문, select 결과는 재료 사전 이름(양념·물·사전에 없는 이름은 빠짐)
 */
public record ReferenceRecipe(String title, List<String> ingredientNames) {

	private static final Pattern PARENTHESES = Pattern.compile("\\(.*?\\)");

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
	 * <li>고른 레시피의 재료는 재료 사전 이름으로 바꿔 돌려준다(원본 재료 순서, 중복 없음).</li>
	 * <li>제목에 재료 원문(사전 이름·별칭과 정확히 같지 않은 재료 이름, {@link MealPlanCombinationRules#isDictionaryName})이
	 * 들어 있으면 제목을 빼고(null) 재료만 돌려준다. 원문이 없는 제목("돼지고기 김치찌개")은 그대로 둔다.</li>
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
			Set<String> keys = keys(candidate.ingredientNames(), rules);
			Set<String> overlap = new HashSet<>(keys);
			overlap.retainAll(fridgeKeys);
			if (!overlap.isEmpty()) {
				String title = candidate.typedNameInTitle(rules) ? null : candidate.title();
				scored.add(new Scored(new ReferenceRecipe(title, List.copyOf(keys)), overlap.size()));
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
			String title = item.recipe().title();
			if (title == null || titles.add(title.strip())) {
				selected.add(item.recipe());
			}
		}
		return List.copyOf(selected);
	}

	/** 제목에 재료 원문(사전 이름·별칭과 정확히 같지 않은 재료 이름)이 들어 있는지. 띄어쓰기·괄호 안 글은 무시한다 */
	private boolean typedNameInTitle(MealPlanCombinationRules rules) {
		if (title == null || title.isBlank()) {
			return false;
		}
		String compactTitle = compact(title);
		return ingredientNames.stream()
				.filter(name -> name != null && !name.isBlank() && !rules.isDictionaryName(name))
				.map(ReferenceRecipe::compact)
				.anyMatch(name -> !name.isEmpty() && compactTitle.contains(name));
	}

	private static String compact(String text) {
		return PARENTHESES.matcher(text.strip().replace(" ", "")).replaceAll("");
	}

	private boolean contains(AllergenIngredients allergens) {
		return allergens.matches(title) || ingredientNames.stream().anyMatch(allergens::matches);
	}

	/** 재료 사전 이름(원래 순서, 중복 없음). 양념·물·사전에 없는 이름은 빠진다 */
	private static Set<String> keys(Collection<String> names, MealPlanCombinationRules rules) {
		return names.stream()
				.map(rules::keyOf)
				.flatMap(Optional::stream)
				.collect(Collectors.toCollection(LinkedHashSet::new));
	}

	private record Scored(ReferenceRecipe recipe, int overlap) {
	}
}
