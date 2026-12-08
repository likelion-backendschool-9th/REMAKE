package com.remake.mealplan.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;

/**
 * 식단표 요리 고르기의 재료 n인분 양(#707). 요리의 필수 재료·곁재료를 냉장고 단위로 얼마나 쓸지 정한다.
 * <p>
 * 1인분 양은 base.md 4절과 시제품 어림값. 실측으로 고친다.
 * <p>
 * 표는 위에서부터 먼저 맞는 줄을 쓴다(이름은 {@link MealPlanIngredientNames#canonical}로 본다). 줄이 맞았는데 그 단위의 값이
 * 없으면 비어 있다(그 단위로 양을 정할 수 없음). 단위가 조건에 든 줄(조금만 쓰는 것 G·KG, 개수 단위 이름별 값)만 단위가 맞지 않으면
 * 다음 줄로 넘어간다.
 * <ol>
 * <li>쌀: G 80·KG 0.08, 죽이면 G 40·KG 0.04</li>
 * <li>계란: EA 1·G 50, 고단백 필수는 EA 2·G 100</li>
 * <li>이름에 "두부": EA·PACK 0.3, G 90, KG 0.09</li>
 * <li>조금만 쓰는 것(G·KG일 때만): 버터 10, 마늘 5, 다진마늘 5, 생강 3, 깨 2, 김 2, 치즈 20, 잼 15, 마요네즈 10, 케첩 15 (g)</li>
 * <li>양념(SEASONING): G·ML 10, KG·L 0.01</li>
 * <li>개수 단위(EA·PACK·SHEET·PIECE) 이름별 값: 오징어 0.5, 문어 0.25, 스팸·통조림햄·통조림옥수수 0.3, 통닭 0.5, 식빵·모닝빵 2,
 * 바게트 0.3, 낫토·참치캔·전복·게·꽃게·홍게 1</li>
 * <li>고기·해산물(MEAT·SEAFOOD): G 100·KG 0.1, 개수 단위는 MEAT 1·SEAFOOD 0.5</li>
 * <li>이름에 "김치": G 100·KG 0.1. 면(면·국수·소면·중면·우동·파스타·스파게티·당면·칼국수·라면이 든 이름): G 100·KG 0.1, EA 1</li>
 * <li>떡으로 시작: G 150. 우유: ML 200·L 0.2. 이름에 요거트: G 100·ML 100·EA 1. 시리얼·그래놀라·오트밀: G 40</li>
 * <li>채소(VEGETABLE): G 50, KG 0.05, BUNCH 0.1, PACK 0.25, EA는 양배추·배추·무·단호박 0.1 / 감자·고구마 0.5 / 그 밖 0.3</li>
 * <li>그 밖: G 100, KG 0.1, ML 100, L 0.1, EA·PIECE·SHEET 1, PACK 0.5, BUNCH 0.1</li>
 * </ol>
 * 역할·목적 보정(base.md 4절 고단백 Q2):
 * <ul>
 * <li>고단백(HIGH_PROTEIN) 필수 고기·해산물·두부는 × 1.5. 개수 단위이고 1인분 값이 1 이상이면 1인분 기준으로 반올림한 정수
 * (참치캔 1 → 2), 1 미만이면 소수 그대로(생선 0.5 → 0.75). 계란은 표의 고단백 값</li>
 * <li>곁재료(SIDE)는 개수 단위 이름별 값·고기·해산물·그 밖 줄만 절반. 나머지 줄은 그대로</li>
 * </ul>
 */
public final class MealPlanPortions {

	public enum Role {
		REQUIRED, SIDE
	}

	/**
	 * @param porridge 죽이면 쌀을 절반만 쓴다
	 */
	public record Serving(MealPurpose purpose, int servings, boolean porridge) {

		public Serving {
			if (purpose == null) {
				throw new IllegalArgumentException("식단 목적이 필요합니다.");
			}
			if (servings < 1) {
				throw new IllegalArgumentException("인원은 1명 이상이어야 합니다.");
			}
		}
	}

	private static final int AMOUNT_SCALE = 3;
	private static final BigDecimal HIGH_PROTEIN_RATE = new BigDecimal("1.5");
	private static final BigDecimal SIDE_RATE = new BigDecimal("0.5");

	private static final Set<IngredientUnit> COUNT_UNITS = Set.of(IngredientUnit.EA, IngredientUnit.PACK,
			IngredientUnit.SHEET, IngredientUnit.PIECE);

	/** 조금만 쓰는 것: 1인분 g(G·KG일 때만). */
	private static final Map<String, BigDecimal> SMALL_GRAMS = Map.of("버터", bd("10"), "마늘", bd("5"), "다진마늘", bd("5"),
			"생강", bd("3"), "깨", bd("2"), "김", bd("2"), "치즈", bd("20"), "잼", bd("15"), "마요네즈", bd("10"), "케첩", bd("15"));

	/** 개수 단위(EA·PACK·SHEET·PIECE) 이름별 1인분 값. */
	private static final Map<String, BigDecimal> COUNT_VALUES = Map.ofEntries(
			Map.entry("오징어", bd("0.5")), Map.entry("문어", bd("0.25")), Map.entry("스팸", bd("0.3")),
			Map.entry("통조림햄", bd("0.3")), Map.entry("통조림옥수수", bd("0.3")), Map.entry("통닭", bd("0.5")),
			Map.entry("식빵", bd("2")), Map.entry("모닝빵", bd("2")), Map.entry("바게트", bd("0.3")),
			Map.entry("낫토", bd("1")), Map.entry("참치캔", bd("1")), Map.entry("전복", bd("1")), Map.entry("게", bd("1")),
			Map.entry("꽃게", bd("1")), Map.entry("홍게", bd("1")));

	private static final List<String> NOODLE_WORDS = List.of("국수", "소면", "중면", "우동", "파스타", "스파게티", "당면",
			"칼국수", "라면");
	private static final String NOODLE = "면";
	private static final Set<String> CEREALS = Set.of("시리얼", "그래놀라", "오트밀");
	private static final List<String> VEGETABLE_LARGE = List.of("양배추", "배추", "무", "단호박");
	private static final List<String> VEGETABLE_ROOT = List.of("감자", "고구마");

	private final MealPlanIngredientNames names;

	public MealPlanPortions(MealPlanIngredientNames names) {
		this.names = Objects.requireNonNull(names);
	}

	/**
	 * n인분 양(그 단위). 1인분 양 × 인원을 소수 셋째 자리로 반올림(HALF_UP)하고 끝의 0을 지운다(정수는 소수 자리 0).
	 *
	 * @param category 재료 카테고리. null이면 사전 카테고리(사전에 없으면 "그 밖")
	 * @return 그 단위로 양을 정할 수 없으면 비어 있다
	 */
	public Optional<BigDecimal> amount(String name, IngredientCategoryCode category, IngredientUnit unit, Role role,
			Serving serving) {
		Objects.requireNonNull(name);
		Objects.requireNonNull(unit);
		Objects.requireNonNull(role);
		Objects.requireNonNull(serving);
		IngredientCategoryCode resolved = category != null ? category : names.categoryOf(name).orElse(null);
		return perServing(names.canonical(name), resolved, unit, role, serving)
				.map(perServing -> normalize(perServing.multiply(BigDecimal.valueOf(serving.servings()))));
	}

	private Optional<BigDecimal> perServing(String name, IngredientCategoryCode category, IngredientUnit unit, Role role,
			Serving serving) {
		boolean highProteinRequired = role == Role.REQUIRED && serving.purpose() == MealPurpose.HIGH_PROTEIN;
		boolean side = role == Role.SIDE;

		if (names.isRice(name)) {
			return serving.porridge()
					? byUnit(unit, Map.of(IngredientUnit.G, bd("40"), IngredientUnit.KG, bd("0.04")))
					: byUnit(unit, Map.of(IngredientUnit.G, bd("80"), IngredientUnit.KG, bd("0.08")));
		}
		if (names.isEgg(name)) {
			return highProteinRequired
					? byUnit(unit, Map.of(IngredientUnit.EA, bd("2"), IngredientUnit.G, bd("100")))
					: byUnit(unit, Map.of(IngredientUnit.EA, bd("1"), IngredientUnit.G, bd("50")));
		}
		if (name.contains("두부")) {
			return byUnit(unit, Map.of(IngredientUnit.EA, bd("0.3"), IngredientUnit.PACK, bd("0.3"), IngredientUnit.G,
					bd("90"), IngredientUnit.KG, bd("0.09")))
					.map(value -> highProteinRequired ? value.multiply(HIGH_PROTEIN_RATE) : value);
		}
		if (SMALL_GRAMS.containsKey(name) && (unit == IngredientUnit.G || unit == IngredientUnit.KG)) {
			return Optional.of(gramsIn(SMALL_GRAMS.get(name), unit));
		}
		if (category == IngredientCategoryCode.SEASONING) {
			return byUnit(unit, Map.of(IngredientUnit.G, bd("10"), IngredientUnit.ML, bd("10"), IngredientUnit.KG,
					bd("0.01"), IngredientUnit.L, bd("0.01")));
		}
		boolean meatOrSeafood = category == IngredientCategoryCode.MEAT || category == IngredientCategoryCode.SEAFOOD;
		if (COUNT_UNITS.contains(unit) && COUNT_VALUES.containsKey(name)) {
			return Optional.of(adjust(COUNT_VALUES.get(name), true, meatOrSeafood && highProteinRequired, side));
		}
		if (meatOrSeafood) {
			BigDecimal count = category == IngredientCategoryCode.MEAT ? bd("1") : bd("0.5");
			return byUnit(unit, Map.of(IngredientUnit.G, bd("100"), IngredientUnit.KG, bd("0.1"), IngredientUnit.EA, count,
					IngredientUnit.PACK, count, IngredientUnit.SHEET, count, IngredientUnit.PIECE, count))
					.map(value -> adjust(value, COUNT_UNITS.contains(unit), highProteinRequired, side));
		}
		if (name.contains("김치")) {
			return byUnit(unit, Map.of(IngredientUnit.G, bd("100"), IngredientUnit.KG, bd("0.1")));
		}
		if (isNoodle(name)) {
			return byUnit(unit, Map.of(IngredientUnit.G, bd("100"), IngredientUnit.KG, bd("0.1"), IngredientUnit.EA,
					bd("1")));
		}
		if (name.startsWith("떡")) {
			return byUnit(unit, Map.of(IngredientUnit.G, bd("150")));
		}
		if (name.equals("우유")) {
			return byUnit(unit, Map.of(IngredientUnit.ML, bd("200"), IngredientUnit.L, bd("0.2")));
		}
		if (name.contains("요거트")) {
			return byUnit(unit, Map.of(IngredientUnit.G, bd("100"), IngredientUnit.ML, bd("100"), IngredientUnit.EA,
					bd("1")));
		}
		if (CEREALS.contains(name)) {
			return byUnit(unit, Map.of(IngredientUnit.G, bd("40")));
		}
		if (category == IngredientCategoryCode.VEGETABLE) {
			return byUnit(unit, Map.of(IngredientUnit.G, bd("50"), IngredientUnit.KG, bd("0.05"), IngredientUnit.BUNCH,
					bd("0.1"), IngredientUnit.PACK, bd("0.25"), IngredientUnit.EA, vegetableEach(name)));
		}
		return byUnit(unit, Map.of(IngredientUnit.G, bd("100"), IngredientUnit.KG, bd("0.1"), IngredientUnit.ML, bd("100"),
				IngredientUnit.L, bd("0.1"), IngredientUnit.EA, bd("1"), IngredientUnit.PIECE, bd("1"),
				IngredientUnit.SHEET, bd("1"), IngredientUnit.PACK, bd("0.5"), IngredientUnit.BUNCH, bd("0.1")))
				.map(value -> adjust(value, COUNT_UNITS.contains(unit), false, side));
	}

	/**
	 * 고단백 필수면 × 1.5(개수 단위이고 1 이상이면 1인분 기준 반올림한 정수), 곁재료면 절반.
	 */
	private static BigDecimal adjust(BigDecimal perServing, boolean countUnit, boolean highProteinRequired, boolean side) {
		if (highProteinRequired) {
			BigDecimal raised = perServing.multiply(HIGH_PROTEIN_RATE);
			return countUnit && perServing.compareTo(BigDecimal.ONE) >= 0
					? raised.setScale(0, RoundingMode.HALF_UP)
					: raised;
		}
		return side ? perServing.multiply(SIDE_RATE) : perServing;
	}

	private static boolean isNoodle(String name) {
		return name.equals(NOODLE) || NOODLE_WORDS.stream().anyMatch(name::contains);
	}

	/** 채소 1개 양: 큰 채소(양배추 등) 0.1, 뿌리 채소(감자·고구마) 0.5, 그 밖 0.3. 큰 채소를 먼저 본다(양배추 ⊃ 배추). */
	private static BigDecimal vegetableEach(String name) {
		if (VEGETABLE_LARGE.stream().anyMatch(name::contains)) {
			return bd("0.1");
		}
		if (VEGETABLE_ROOT.stream().anyMatch(name::contains)) {
			return bd("0.5");
		}
		return bd("0.3");
	}

	private static BigDecimal gramsIn(BigDecimal grams, IngredientUnit unit) {
		return unit == IngredientUnit.KG ? grams.movePointLeft(3) : grams;
	}

	private static Optional<BigDecimal> byUnit(IngredientUnit unit, Map<IngredientUnit, BigDecimal> values) {
		return Optional.ofNullable(values.get(unit));
	}

	/** 소수 셋째 자리로 반올림하고 끝의 0을 지운다. 300이 3E+2로 바뀌지 않게 정수는 소수 자리 0으로 둔다. */
	private static BigDecimal normalize(BigDecimal amount) {
		BigDecimal stripped = amount.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP).stripTrailingZeros();
		return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
	}

	private static BigDecimal bd(String value) {
		return new BigDecimal(value);
	}
}
