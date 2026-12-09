package com.remake.mealplan.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import com.remake.ingredient.domain.IngredientCategoryCode;

/**
 * 공개 공유 레시피(#576)를 식단표 요리 후보({@link MealPlanDish}, source SHARED) 모양으로 바꾼다(#707 S5).
 * 공유 레시피에는 요리 목록의 유형 코드·끼니·필수 재료 구분이 없어 제목과 재료 이름으로 짐작한다. 결과는 저장하지 않는다(매번 메모리).
 * <ul>
 * <li>제목에 재료 원문(사전 이름·별칭과 정확히 같지 않은 재료 이름, 사용자가 냉장고에 직접 적은 이름)이 들어 있으면 후보가 아니다(P2).
 * 칸 레시피 제목이 되어 화면과 AI 요청에 그대로 나가기 때문이다. 판정은 #576 공유 레시피 제목 거르기 규칙(띄어쓰기·괄호 안 글 무시)</li>
 * <li>재료 이름은 사전 이름으로 바꾼다. 사전 이름과 같으면 그 이름, 아니면 이름에 든 사전 이름({@link MealPlanCombinationRules#keyOf}).
 * 쌀로 읽히는 이름(밥·현미 등)은 쌀이다. 사전에 없는 재료·물·기본 양념 11가지는 버린다. 같은 이름은 한 번만 쓴다</li>
 * <li>필수 재료 = 제목에 든 재료(두 글자 이상, "무"가 "무침"에 걸리지 않게) + 단백질 재료. 둘 다 없으면 첫 재료.
 * 쌀이 있으면 필수 재료 맨 앞에 쌀. 곁재료 = 나머지</li>
 * <li>유형 코드 = 제목 끝말 표({@link #codeOf}). 표에 없으면 {@link #OTHER_CODE}</li>
 * <li>끼니 = 조리 15분 이하이고 아침 유형(죽·토스트·샌드위치·국·계란 요리 등)이면 아침·점심·저녁, 아니면 점심·저녁</li>
 * <li>채소 수 = 사전 카테고리가 VEGETABLE인 재료 수, protein = 필수 재료에 단백질 재료가 있음(요리 목록과 같은 기준, 단백질 재료는
 * 늘 필수에 들어간다), 조리 시간 = 레시피 조리 시간</li>
 * </ul>
 */
public final class SharedDishEstimator {

	/** 공유 레시피 후보 key 앞말. 뒤에 원본 레시피 id가 붙는다 */
	public static final String KEY_PREFIX = "S-";
	/** 제목 끝말 표에 없는 요리의 유형 코드(기타). 묶음 글자 X는 요리 목록에 없어 다른 요리와 묶음·유형이 겹치지 않는다 */
	public static final String OTHER_CODE = "X99";
	/** 이 시간 이하인 아침 유형만 아침에도 낸다 */
	static final int BREAKFAST_MAX_MINUTES = 15;

	/** 아침에 낼 수 있는 유형: base.md 5-5 표의 아침 칸(B1~B11)과 국(S02, 요리 목록의 아침 국) */
	private static final Set<String> BREAKFAST_CODES = Set.of("L01", "L02", "L03", "L04", "R01", "R02", "R03", "R04",
			"R05", "R06", "P01", "P02", "S02");
	private static final Pattern PARENTHESES = Pattern.compile("\\(.*?\\)");
	/** 제목에서 재료를 찾을 때 재료 이름의 최소 글자 수 */
	private static final int MIN_TITLE_INGREDIENT_LENGTH = 2;

	/**
	 * 제목 끝말 → 공통 유형 코드(base.md 5-5). 긴 끝말부터 맞춘다(볶음밥이 밥·볶음보다 먼저).
	 * 요리 목록 264개 이름에 대 보면 5개 빼고 같은 코드가 나온다(SharedDishEstimatorCatalogTest).
	 */
	private static final Map<String, String> SUFFIX_CODES = Map.ofEntries(
			// R 밥 요리
			Map.entry("덮밥", "R01"), Map.entry("계란밥", "R01"), Map.entry("비빔밥", "R02"), Map.entry("볶음밥", "R03"),
			Map.entry("죽", "R04"), Map.entry("주먹밥", "R05"), Map.entry("초밥", "R05"), Map.entry("김밥", "R06"),
			Map.entry("카레", "R07"), Map.entry("라이스", "R07"), Map.entry("짜장밥", "R07"), Map.entry("오므라이스", "R08"),
			Map.entry("리조또", "R08"), Map.entry("밥", "R09"), Map.entry("솥밥", "R09"), Map.entry("영양밥", "R09"),
			Map.entry("쌈밥", "R10"),
			// N 면
			Map.entry("면", "N01"), Map.entry("국수", "N01"), Map.entry("라면", "N02"), Map.entry("우동", "N02"),
			Map.entry("파스타", "N03"), Map.entry("스파게티", "N03"), Map.entry("까르보나라", "N03"),
			Map.entry("알리오올리오", "N03"), Map.entry("볼로네제", "N03"), Map.entry("볶음면", "N04"),
			Map.entry("볶음우동", "N04"), Map.entry("야끼소바", "N04"), Map.entry("잡채", "N04"), Map.entry("냉면", "N05"),
			Map.entry("쌀국수", "N05"), Map.entry("막국수", "N05"), Map.entry("쫄면", "N05"),
			// S 국물
			Map.entry("찌개", "S01"), Map.entry("국", "S02"), Map.entry("탕", "S03"), Map.entry("육개장", "S03"),
			Map.entry("전골", "S04"), Map.entry("샤브샤브", "S04"), Map.entry("나베", "S04"), Map.entry("수프", "S05"),
			Map.entry("스프", "S05"), Map.entry("스튜", "S05"),
			// M 메인 반찬
			Map.entry("볶음", "M01"), Map.entry("불고기", "M01"), Map.entry("두루치기", "M01"), Map.entry("닭갈비", "M01"),
			Map.entry("마파두부", "M01"), Map.entry("두부김치", "M01"), Map.entry("구이", "M02"), Map.entry("스테이크", "M02"),
			Map.entry("떡갈비", "M02"), Map.entry("조림", "M03"), Map.entry("찜", "M04"), Map.entry("찜닭", "M04"),
			Map.entry("무침", "M05"), Map.entry("나물", "M05"), Map.entry("겉절이", "M05"), Map.entry("전", "M06"),
			Map.entry("부침", "M06"), Map.entry("부침개", "M06"), Map.entry("동그랑땡", "M06"), Map.entry("튀김", "M07"),
			Map.entry("까스", "M07"), Map.entry("가스", "M07"), Map.entry("강정", "M07"), Map.entry("탕수육", "M07"),
			Map.entry("깐풍기", "M07"),
			// P 빵
			Map.entry("토스트", "P01"), Map.entry("샌드위치", "P02"), Map.entry("그라탕", "P03"), Map.entry("피자", "P03"),
			Map.entry("버거", "P03"), Map.entry("타코", "P03"), Map.entry("퀘사디아", "P03"),
			// L 가벼운 요리
			Map.entry("스크램블", "L01"), Map.entry("계란말이", "L01"), Map.entry("오믈렛", "L01"),
			Map.entry("계란프라이", "L01"), Map.entry("샐러드", "L02"), Map.entry("요거트", "L03"),
			Map.entry("요거트볼", "L03"), Map.entry("파르페", "L03"), Map.entry("시리얼", "L04"), Map.entry("그래놀라", "L04"),
			Map.entry("우유", "L04"), Map.entry("오트밀", "L04"), Map.entry("포리지", "L04"),
			// K 분식
			Map.entry("떡볶이", "K01"), Map.entry("라볶이", "K01"), Map.entry("만두", "K01"), Map.entry("만둣국", "K01"));
	private static final List<String> SUFFIXES_LONGEST_FIRST = SUFFIX_CODES.keySet().stream()
			.sorted(Comparator.comparingInt(String::length).reversed().thenComparing(Comparator.naturalOrder()))
			.toList();

	private final MealPlanCombinationRules rules;
	private final MealPlanIngredientNames names;

	public SharedDishEstimator(MealPlanCombinationRules rules) {
		this.rules = rules;
		this.names = new MealPlanIngredientNames(rules);
	}

	/**
	 * 공유 레시피 하나를 요리 후보로 바꾼다. 후보가 될 수 없으면 비어 있다: 제목이 비었거나 재료 원문이 들었음, 조리 시간이 1분 미만,
	 * 사전 이름으로 바꾼 재료가 하나도 없음.
	 *
	 * @param ingredientNames 원본 레시피의 재료 이름(원문, 화면 순서)
	 */
	public Optional<MealPlanDish> estimate(Long recipeId, String title, List<String> ingredientNames, int minutes,
			int saveCount) {
		if (recipeId == null || title == null || title.isBlank() || minutes < 1) {
			return Optional.empty();
		}
		List<String> rawNames = ingredientNames.stream().filter(name -> name != null && !name.isBlank()).toList();
		String compactTitle = compact(title);
		if (typedNameInTitle(compactTitle, rawNames)) {
			return Optional.empty();
		}
		// 사전 이름 → 그 이름이 된 원문들(공백·괄호 뺌). 제목 재료는 둘 중 하나가 제목에 있으면 된다("소고기무국" ↔ 쇠고기)
		Map<String, List<String>> written = new LinkedHashMap<>();
		for (String raw : rawNames) {
			dictionaryName(raw).ifPresent(name -> written.computeIfAbsent(name, k -> new ArrayList<>()).add(compact(raw)));
		}
		LinkedHashSet<String> ingredients = new LinkedHashSet<>(written.keySet());
		boolean rice = ingredients.remove(MealPlanIngredientNames.RICE);
		if (ingredients.isEmpty() && !rice) {
			return Optional.empty();
		}
		List<String> required = new ArrayList<>();
		if (rice) {
			required.add(MealPlanIngredientNames.RICE);
		}
		List<String> titleOrProtein = ingredients.stream()
				.filter(name -> names.isProtein(name) || inTitle(compactTitle, name)
						|| written.get(name).stream().anyMatch(raw -> inTitle(compactTitle, raw)))
				.toList();
		List<String> main = titleOrProtein.isEmpty() && !ingredients.isEmpty()
				? List.of(ingredients.getFirst())
				: titleOrProtein;
		required.addAll(main);
		List<String> side = ingredients.stream().filter(name -> !main.contains(name)).toList();
		String code = codeOf(title);
		Set<MealType> meals = minutes <= BREAKFAST_MAX_MINUTES && BREAKFAST_CODES.contains(code)
				? EnumSet.allOf(MealType.class)
				: EnumSet.of(MealType.LUNCH, MealType.DINNER);
		boolean protein = required.stream().anyMatch(names::isProtein);
		int vegetables = (int) ingredients.stream()
				.filter(name -> names.categoryOf(name).filter(IngredientCategoryCode.VEGETABLE::equals).isPresent())
				.count();
		return Optional.of(new MealPlanDish(KEY_PREFIX + recipeId, title.strip(), code, minutes, meals, required, side,
				protein, vegetables, null, MealPlanDish.Source.SHARED, Math.max(saveCount, 0)));
	}

	/** 제목 끝말로 정한 공통 유형 코드. 띄어쓰기·괄호 안 글은 무시하고, 표에 없으면 {@link #OTHER_CODE}. */
	public static String codeOf(String title) {
		String compactTitle = compact(title);
		for (String suffix : SUFFIXES_LONGEST_FIRST) {
			if (compactTitle.endsWith(suffix)) {
				return SUFFIX_CODES.get(suffix);
			}
		}
		return OTHER_CODE;
	}

	/**
	 * 재료 원문의 사전 이름. 쌀로 읽히면 쌀, 사전 이름과 같으면 그 기준 이름, 아니면 이름에 든 사전 이름(무리 이름이 사전에 없으면 버림).
	 * 물·기본 양념·사전에 없는 이름은 비어 있다.
	 */
	private Optional<String> dictionaryName(String raw) {
		String bare = compact(raw);
		if (bare.isEmpty()) {
			return Optional.empty();
		}
		Optional<String> key = rules.keyOf(raw);
		if (key.filter(MealPlanIngredientNames.RICE::equals).isPresent()) {
			return Optional.of(MealPlanIngredientNames.RICE);
		}
		Optional<String> name = names.categoryOf(bare).isPresent()
				? Optional.of(names.canonical(bare))
				: key.filter(k -> names.categoryOf(k).isPresent()).map(names::canonical);
		return name.filter(n -> !names.isBasicSeasoning(n) && !rules.skippedNames().contains(n));
	}

	/** 제목에 재료 원문(사전 이름·별칭과 정확히 같지 않은 재료 이름)이 들어 있는지(#576 규칙). */
	private boolean typedNameInTitle(String compactTitle, List<String> rawNames) {
		return rawNames.stream()
				.filter(name -> !names.isDictionaryName(name))
				.map(SharedDishEstimator::compact)
				.anyMatch(name -> !name.isEmpty() && compactTitle.contains(name));
	}

	private static boolean inTitle(String compactTitle, String name) {
		return name.length() >= MIN_TITLE_INGREDIENT_LENGTH && compactTitle.contains(name);
	}

	private static String compact(String text) {
		return PARENTHESES.matcher(text.strip().replace(" ", "")).replaceAll("");
	}
}
