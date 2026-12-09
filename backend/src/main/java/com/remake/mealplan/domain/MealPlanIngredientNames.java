package com.remake.mealplan.domain;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.remake.ingredient.domain.IngredientCategoryCode;

/**
 * 식단표 요리 고르기의 재료 이름 규칙(#707). 요리 재료 ↔ 냉장고 재료 이름 맞추기, 쌀·계란·기본 양념·단백질 재료 판정.
 * 동의어와 사전 이름은 식약처 사전(MealPlanCombinationRules)의 값을 쓴다.
 */
public final class MealPlanIngredientNames {

	/** 기본 양념 11가지(냉장고에 없어도 요리를 고를 수 있음, AI가 더 쓸 수 있는 유일한 재료). 순서는 지시문에 그대로 쓴다. */
	public static final List<String> BASIC_SEASONINGS = List.of("소금", "설탕", "간장", "식용유", "참기름", "후추", "고춧가루",
			"고추장", "된장", "식초", "깨");

	public static final String RICE = "쌀";
	public static final String EGG = "계란";

	private static final Set<String> EGG_NAMES = Set.of("계란", "달걀");
	/** 기본 양념의 다른 표기 → 기준 이름. */
	private static final Map<String, String> SEASONING_ALIASES = Map.of("진간장", "간장", "국간장", "간장", "참깨", "깨",
			"통깨", "깨");
	/** 100g당 단백질 10g 이상 재료(설계 4절). 두부·어묵·맛살·조개·굴·만두·우유·요거트·치즈·명란·날치알·김은 넣지 않는다. */
	private static final Set<String> PROTEIN_NAMES = Set.of("돼지고기", "소고기", "닭고기", "닭가슴살", "오리고기", "베이컨", "햄",
			"스팸", "소시지", "참치캔", "계란", "유부", "낫토", "오징어", "낙지", "주꾸미", "새우", "연어", "고등어", "갈치", "꽁치", "삼치",
			"조기", "명태", "북어", "장어", "전복", "골뱅이통조림", "꼬막", "우렁이");

	/**
	 * 포함으로 맞추지 않는 짝(#707 A2 ③): 요리 재료 기준 이름 → 냉장고 이름에 이 낱말이 들어 있으면 같은 카테고리여도 다른 재료.
	 * 요리 목록 재료가 사전 이름에 포함되는 짝(12-09 55개) 중 카테고리가 같은데 뜻이 다른 것. 새 재료가 생기면 같은 방식으로 뽑아 더한다.
	 */
	static final Map<String, List<String>> BLOCKED_CONTAINS = Map.of(
			"배추", List.of("양배추"), // 방울양배추도 양배추가 들어 있어 막힘. 알배추·얼갈이배추는 배추
			"양배추", List.of("방울양배추"),
			"상추", List.of("양상추"),
			"두부", List.of("두부면", "순두부"),
			"고추장", List.of("초고추장"));

	/**
	 * 부위 묶음에 쓰는 무리의 카테고리(#746). 사전 무리 중 이름이 고기·해산물인 것(돼지고기·쇠고기·닭고기·새우)만 쓴다.
	 * 김치(깍두기)·면(라면)·파(쪽파)·버섯처럼 무리 안에서 뜻이 달라질 수 있는 무리는 쓰지 않는다.
	 */
	private static final Set<IngredientCategoryCode> PART_GROUP_CATEGORIES = Set.of(IngredientCategoryCode.MEAT,
			IngredientCategoryCode.SEAFOOD);
	/**
	 * 부위 무리에 넣지 않는 낱말(#746 담당 결정 12-09): 이미 양념된 고기라 다른 요리의 고기로 쓰기 어색하다. 이 낱말이 든 냉장고 이름
	 * (불고기·소불고기·한우 불고기·돼지불고기)은 어느 무리에도 들지 않고, "불고기" 이름의 요리에만 같은 이름·포함으로 붙는다.
	 */
	private static final Set<String> SEASONED_PART_WORDS = Set.of("불고기");

	private final MealPlanCombinationRules rules;
	/** 재료 사전에 없는 요리 재료의 카테고리(dishes.json ingredientCategories, #707 12-09). 사전에 없을 때만 본다. */
	private final Map<String, IngredientCategoryCode> extraCategories;
	/** PROTEIN_NAMES를 기준 이름으로 바꾼 것(사전 동의어 소고기 → 쇠고기도 맞게). */
	private final Set<String> proteinKeys;
	/** 부위 이름(공백 뺀 것, 사전 동의어 표기 포함: 소고기) → 무리 기준 이름(쇠고기). PART_GROUP_CATEGORIES 무리만(#746). */
	private final Map<String, String> partGroups;

	public MealPlanIngredientNames(MealPlanCombinationRules rules) {
		this(rules, Map.of());
	}

	public MealPlanIngredientNames(MealPlanCombinationRules rules, Map<String, IngredientCategoryCode> extraCategories) {
		this.rules = rules;
		this.extraCategories = Map.copyOf(extraCategories);
		this.proteinKeys = PROTEIN_NAMES.stream().map(this::canonical).collect(Collectors.toUnmodifiableSet());
		this.partGroups = partGroups(rules);
	}

	private static Map<String, String> partGroups(MealPlanCombinationRules rules) {
		Map<String, String> result = new HashMap<>();
		rules.groups().forEach((member, group) -> {
			String groupKey = rules.synonyms().getOrDefault(group.strip(), group.strip());
			// 사전에 카테고리가 없는 무리(면·파)도 있다. Set.of는 null을 물으면 예외라 먼저 거른다
			IngredientCategoryCode category = rules.catalog().get(groupKey);
			if (category == null || !PART_GROUP_CATEGORIES.contains(category) || isSeasonedPart(compact(member))) {
				return;
			}
			result.put(compact(member), groupKey);
			// 동의어 표기(소고기 → 쇠고기)도 같은 무리로: "소고기 등심"이 쇠고기 무리에 들게
			rules.synonyms().forEach((spelling, target) -> {
				if (target.equals(member.strip())) {
					result.put(compact(spelling), groupKey);
				}
			});
		});
		return Map.copyOf(result);
	}

	private static String compact(String name) {
		return name.strip().replace(" ", "");
	}

	private static boolean isSeasonedPart(String compactName) {
		return SEASONED_PART_WORDS.stream().anyMatch(compactName::contains);
	}

	/** 기준 이름: 앞뒤 공백을 지우고, 계란·달걀은 계란, 기본 양념 다른 표기는 기준 양념, 그 밖은 사전 동의어. */
	public String canonical(String name) {
		String n = name.strip();
		if (EGG_NAMES.contains(n)) {
			return EGG;
		}
		String seasoning = SEASONING_ALIASES.get(n);
		if (seasoning != null) {
			return seasoning;
		}
		return rules.synonyms().getOrDefault(n, n);
	}

	/**
	 * 냉장고 줄에 붙일 수 있는 같은 재료인지: {@link #sameName} 또는 {@link #contains}. 붙일 줄을 찾을 때는 같은 이름 줄을 먼저 다 보고,
	 * 없을 때만 포함 줄을 본다(#707 A2 ①, 부르는 쪽이 순서를 지킨다).
	 */
	public boolean matches(String dishIngredient, String fridgeName, IngredientCategoryCode fridgeCategory) {
		return sameName(dishIngredient, fridgeName) || inPartGroup(dishIngredient, fridgeName, fridgeCategory)
				|| contains(dishIngredient, fridgeName, fridgeCategory);
	}

	/**
	 * 냉장고 부위 이름이 요리 재료의 무리에 드는지(#746): 삼겹살·목살 → 돼지고기, 한우·차돌박이·다진 소고기 → 쇠고기, 닭가슴살·닭다리 →
	 * 닭고기, 대하 → 새우. 고기·해산물 무리만 보고, 부위 → 넓은 이름 한쪽만 맞는다(냉장고 닭고기는 요리의 닭가슴살을 채우지 않는다).
	 * 요리 재료의 카테고리와 냉장고 줄의 카테고리가 같아야 한다(닭가슴살소시지 같은 가공품을 막음). 이름이 같으면 {@link #sameName}으로 본다.
	 * 붙일 줄을 찾을 때는 같은 이름 → 무리 → 포함 순서로 본다.
	 */
	public boolean inPartGroup(String dishIngredient, String fridgeName, IngredientCategoryCode fridgeCategory) {
		String a = canonical(dishIngredient);
		if (a.equals(canonical(fridgeName)) || !partGroups.containsValue(a)) {
			return false;
		}
		IngredientCategoryCode dishCategory = categoryOf(dishIngredient).orElse(null);
		if (dishCategory == null || dishCategory != fridgeCategory) {
			return false;
		}
		return partGroupOf(fridgeName).filter(a::equals).isPresent();
	}

	/**
	 * 냉장고 이름의 부위 무리. 무리에 든 이름과 같으면(공백 무시) 그 무리, 아니면 이름 안에 든 무리 이름들(2글자 이상)이 모두 한 무리일 때만
	 * 그 무리("대패삼겹살" → 돼지고기, "소고기 등심" → 쇠고기). 두 무리가 섞이면("소고기 다짐육"), 양념된 고기면("한우 불고기") 정하지 않는다.
	 */
	Optional<String> partGroupOf(String fridgeName) {
		String name = compact(fridgeName);
		if (isSeasonedPart(name)) {
			return Optional.empty();
		}
		String exact = partGroups.get(name);
		if (exact != null) {
			return Optional.of(exact);
		}
		Set<String> found = partGroups.entrySet().stream()
				.filter(entry -> entry.getKey().length() >= 2 && name.contains(entry.getKey()))
				.map(Map.Entry::getValue)
				.collect(Collectors.toSet());
		return found.size() == 1 ? found.stream().findFirst() : Optional.empty();
	}

	/** 기준 이름이 같은지(공백·계란/달걀·양념 다른 표기·사전 동의어를 맞춘 뒤). */
	public boolean sameName(String dishIngredient, String fridgeName) {
		return canonical(dishIngredient).equals(canonical(fridgeName));
	}

	/**
	 * 포함으로 맞는지(#707 A2): 요리 재료 이름(2글자 이상)이 냉장고 이름에 들어 있고, 요리 재료의 카테고리와 냉장고 줄의 카테고리가 같고
	 * (계란 ↔ 계란장조림·두부 ↔ 두부조림처럼 다른 카테고리의 완성 반찬·가공품을 막음), 막는 짝이 아니다(배추 ↔ 양배추처럼 같은 카테고리의
	 * 다른 재료). 카테고리를 모르면 맞추지 않는다. 이름이 같으면 이 메서드가 아니라 {@link #sameName}으로 본다.
	 */
	public boolean contains(String dishIngredient, String fridgeName, IngredientCategoryCode fridgeCategory) {
		String a = canonical(dishIngredient);
		String b = canonical(fridgeName);
		if (a.equals(b) || a.length() < 2 || !b.contains(a)) {
			return false;
		}
		IngredientCategoryCode dishCategory = categoryOf(dishIngredient).orElse(null);
		if (dishCategory == null || dishCategory != fridgeCategory) {
			return false;
		}
		String compact = b.replace(" ", "");
		return BLOCKED_CONTAINS.getOrDefault(a, List.of()).stream().noneMatch(compact::contains);
	}

	public boolean isRice(String name) {
		return RICE.equals(canonical(name));
	}

	public boolean isEgg(String name) {
		return EGG.equals(canonical(name));
	}

	public boolean isBasicSeasoning(String name) {
		return BASIC_SEASONINGS.contains(canonical(name));
	}

	public boolean isProtein(String name) {
		return proteinKeys.contains(canonical(name));
	}

	/** 사전 카테고리. 사전에 없으면 요리 목록의 카테고리 표, 거기에도 없으면 비어 있다. */
	public Optional<IngredientCategoryCode> categoryOf(String name) {
		String key = canonical(name);
		IngredientCategoryCode code = rules.catalog().get(key);
		if (code == null) {
			code = extraCategories.getOrDefault(key, extraCategories.get(name.strip()));
		}
		return Optional.ofNullable(code);
	}
}
