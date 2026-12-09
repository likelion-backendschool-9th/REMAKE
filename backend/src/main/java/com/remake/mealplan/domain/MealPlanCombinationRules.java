package com.remake.mealplan.domain;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import com.remake.ingredient.domain.IngredientCategoryCode;

/**
 * 식단표 재료 사전(#288에서 만든 것, #707 구조2는 사전 부분만 쓴다). 식약처 조리식품 레시피로 만든 표를 앱이 켜질 때 한 번 읽어 바꾸지 않는다
 * (scripts/mfds/build_combination_check.py가 만든 resources/mfds/combination-check.json. 구조1의 조합 검사·이름 고치기·AI 입력
 * 거르기 필드는 파일에 남아 있지만 읽지 않는다).
 * <ul>
 * <li>사전 이름·카테고리·같은 재료 다른 표기: MealPlanIngredientNames(재료 이름 맞추기·카테고리)</li>
 * <li>{@link #isDictionaryName}: 공유 레시피 제목에 사용자가 입력한 재료 이름이 들었는지(#576 규칙). 공유 레시피 연결(후속 이슈)에서 쓴다</li>
 * <li>{@link #keyOf}: 공유 레시피 재료 이름을 사전 이름에 맞추기. 공유 레시피 연결(후속 이슈)에서 쓴다</li>
 * </ul>
 * 재료 이름은 정리 스크립트와 같은 규칙으로 검사 키에 맞춘다: 4글자 이하 "○○밥"(볶음밥 아님)은 쌀 → 고침표 → 사전 이름과 같음 →
 * 사전 이름(두 글자 이상)이 들어 있으면 가장 긴 것(같은 길이면 이름에서 더 뒤에 있는 것: 당근주스 → 주스) → 같은 재료 다른 표기는 기준 이름 → 무리(김치류·면류 등)는
 * 무리 이름. 사전과 못 맞춘 이름, 양념(SEASONING), 물·생수·육수는 키가 없다.
 *
 * @param catalog      재료 사전 이름 → 카테고리(V5 마이그레이션 사본)
 * @param synonyms     같은 재료 다른 표기 → 기준 이름
 * @param aliases      재료 이름(공백 뺀 것) → 고침표 값. 사전 이름이 null이면 사전과 연결하지 않는다
 * @param groups       무리에 든 재료 → 무리 이름
 * @param skippedNames 키를 주지 않는 이름(물·생수·육수)
 */
public record MealPlanCombinationRules(Map<String, IngredientCategoryCode> catalog, Map<String, String> synonyms,
		Map<String, Alias> aliases, Map<String, String> groups, Set<String> skippedNames) {

	/** 이름 안에서 찾을 사전 이름의 최소 글자 수(IngredientUnitPolicy와 같다) */
	static final int MIN_CONTAINED_NAME_LENGTH = 2;
	/** 이 글자 수 이하의 "○○밥"은 쌀로 본다(정리 스크립트 RICE_MAX_LENGTH와 같다) */
	static final int RICE_MAX_LENGTH = 4;
	static final String RICE = "쌀";
	private static final Set<String> RICE_EXCEPT = Set.of("볶음밥");
	private static final Pattern PARENTHESES = Pattern.compile("\\(.*?\\)");

	/**
	 * 고침표 한 줄.
	 *
	 * @param catalogName  맞출 사전 이름. null이면 사전과 연결하지 않는다
	 * @param categoryCode 카테고리. null이면 사전 카테고리
	 */
	public record Alias(String catalogName, IngredientCategoryCode categoryCode) {
	}

	public MealPlanCombinationRules {
		catalog = Map.copyOf(catalog);
		synonyms = Map.copyOf(synonyms);
		aliases = Map.copyOf(aliases);
		groups = Map.copyOf(groups);
		skippedNames = Set.copyOf(skippedNames);
	}

	/** 빈 사전(테스트 등). */
	public static MealPlanCombinationRules empty() {
		return new MealPlanCombinationRules(Map.of(), Map.of(), Map.of(), Map.of(), Set.of());
	}

	/**
	 * 재료 이름의 검사 키(무리 이름 또는 사전 이름). 사전과 못 맞추거나 양념·물이면 비어 있다.
	 * 정리 스크립트 Rules.key와 같아야 하며, 스크립트가 만든 기대값과 비교하는 테스트가 있다.
	 */
	public Optional<String> keyOf(String name) {
		if (name == null || name.isBlank()) {
			return Optional.empty();
		}
		String stripped = name.strip();
		String bare = PARENTHESES.matcher(stripped).replaceAll("").replace(" ", "");
		if (bare.endsWith("밥") && bare.length() <= RICE_MAX_LENGTH && !RICE_EXCEPT.contains(bare)) {
			stripped = RICE;
		}
		Optional<Alias> matched = match(stripped);
		if (matched.isEmpty()) {
			return Optional.empty();
		}
		String catalogName = canonical(matched.get().catalogName());
		IngredientCategoryCode category = matched.get().categoryCode() != null
				? matched.get().categoryCode()
				: catalog.get(catalogName);
		String key = groups.getOrDefault(catalogName, catalogName);
		if (category == IngredientCategoryCode.SEASONING || skippedNames.contains(key)) {
			return Optional.empty();
		}
		return Optional.of(key);
	}

	/**
	 * 재료 이름이 재료 사전 이름이나 별칭과 정확히 같은지(띄어쓰기·괄호 안 글은 무시, #576 공유 레시피 제목 거르기).
	 * "엄마표 김치"처럼 사전 이름을 품고 있을 뿐이거나({@link #keyOf}는 "김치"로 맞추지만 원문) 아예 못 맞추는 이름은 false다.
	 * 무리로 묶이는 이름("삼겹살")이나 양념("간장")도 사전에 있는 이름이면 true다.
	 * {@link #keyOf}가 쌀로 보는 4글자 이하 "○○밥"(밥·흰밥·현미밥)도 true다. 사전에는 없지만 흔한 재료 이름이라
	 * 원문으로 보면 "김치볶음밥" 같은 제목이 모두 빠진다.
	 */
	public boolean isDictionaryName(String name) {
		if (name == null || name.isBlank()) {
			return false;
		}
		String compact = name.strip().replace(" ", "");
		String base = PARENTHESES.matcher(compact).replaceAll("");
		if (base.endsWith("밥") && base.length() <= RICE_MAX_LENGTH && !RICE_EXCEPT.contains(base)) {
			return true;
		}
		return List.of(compact, base).stream().anyMatch(candidate -> aliases.containsKey(candidate)
				|| catalog.containsKey(candidate) || synonyms.containsKey(candidate));
	}

	/** 고침표 → 사전 이름과 같음 → 사전 이름이 들어 있으면 가장 긴 것. 고침표에서 연결하지 않기로 한 이름은 비어 있다. */
	private Optional<Alias> match(String name) {
		String compact = name.replace(" ", "");
		String base = PARENTHESES.matcher(compact).replaceAll("");
		for (String candidate : List.of(compact, base)) {
			Alias alias = aliases.get(candidate);
			if (alias != null) {
				return alias.catalogName() == null ? Optional.empty() : Optional.of(alias);
			}
		}
		for (String candidate : List.of(compact, base)) {
			if (catalog.containsKey(candidate)) {
				return Optional.of(new Alias(candidate, null));
			}
		}
		return longestContained(base).map(found -> new Alias(found, null));
	}

	/** 이름에 들어 있는 사전 이름(두 글자 이상) 가운데 가장 긴 것. 같은 길이면 이름에서 더 뒤에 있는 것. */
	private Optional<String> longestContained(String name) {
		String best = null;
		int bestIndex = -1;
		for (String catalogName : catalog.keySet()) {
			if (catalogName.length() < MIN_CONTAINED_NAME_LENGTH) {
				continue;
			}
			int index = name.lastIndexOf(catalogName);
			if (index < 0) {
				continue;
			}
			if (best == null || catalogName.length() > best.length()
					|| (catalogName.length() == best.length() && index > bestIndex)) {
				best = catalogName;
				bestIndex = index;
			}
		}
		return Optional.ofNullable(best);
	}

	private String canonical(String name) {
		return synonyms.getOrDefault(name, name);
	}
}
