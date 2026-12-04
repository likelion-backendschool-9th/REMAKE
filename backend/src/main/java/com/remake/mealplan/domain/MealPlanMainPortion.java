package com.remake.mealplan.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.recipe.domain.UnitConversion;

/**
 * 주재료 n인분 양(#556). 식단표 칸의 주재료(가장 많이 쓰는 냉장고 재료)는 1인분 최소량 × 인분 이상 쓴다.
 * <p>
 * 12-03 실측: 지시문에 규칙만 쓰면 가벼운 모델이 "남은 양 ÷ (최소량 × 인분)"을 계산하지 못해 재고가 모자랄 때 양을 줄여
 * 일수를 채웠다(3인분 주재료 미달 칸 61%). 그래서 서버가 재료마다 한 끼 주재료 양과 주재료로 쓸 수 있는 끼니 수를 계산해
 * AI에 보내고({@link #perMeal}, {@link #mealsPossible}), 그래도 어긴 칸은 일수 자르기에서 못 만든 칸으로 본다({@link #meets}).
 * <p>
 * 양은 최소량을 정할 수 있는 재료만 본다: 고기·생선(g·kg), 계란(개), 두부(개·팩 = 모), 김치(g·kg), 면(g·kg).
 * 다른 단위(고기 1팩 등)는 양을 판단하지 않는다(사람이 먹는 양을 서버가 정할 수 없음). 주재료가 될 수 있는 재료를
 * 하나도 쓰지 않은 칸(채소만 쓴 칸)은 어긴 것으로 본다({@link #meets}, 12-04 E2).
 */
public final class MealPlanMainPortion {

	/** 1인분 최소량. 지시문 6번 1인분 기준량의 아래값이다. */
	public static final BigDecimal MEAT_FISH_G = BigDecimal.valueOf(100);
	public static final BigDecimal EGG_EA = BigDecimal.ONE;
	public static final BigDecimal TOFU_EA = new BigDecimal("0.3");
	public static final BigDecimal KIMCHI_G = BigDecimal.valueOf(100);
	public static final BigDecimal NOODLE_G = BigDecimal.valueOf(100);

	private static final BigDecimal G_PER_KG = BigDecimal.valueOf(1000);
	private static final Set<IngredientCategoryCode> MEAT_FISH = Set.of(IngredientCategoryCode.MEAT,
			IngredientCategoryCode.SEAFOOD);
	/**
	 * 카테고리만으로 주재료가 되는 것(E2). 재료 사전에서 햄·소시지·베이컨·스팸은 MEAT, 어묵·참치캔·맛살은 SEAFOOD다.
	 * 유제품(우유·치즈)과 가공품 전체는 넣지 않는다: 냉동야채·즉석밥·통조림옥수수도 가공품이라 "냉동야채 1팩 + 양파 + 당근"이
	 * 주재료 칸으로 통과했다(PR #580 리뷰). 계란·가공품 중 단백질은 이름으로 본다.
	 */
	private static final Set<IngredientCategoryCode> MAIN_KINDS = Set.of(IngredientCategoryCode.MEAT,
			IngredientCategoryCode.SEAFOOD, IngredientCategoryCode.BEAN_TOFU);
	/** 카테고리를 모를 때(테스트 등) 이름으로 고기를 알아본다. */
	private static final List<String> MEAT_NAMES = List.of("돼지고기", "소고기", "닭고기", "닭가슴살", "닭다리", "고기");
	private static final List<String> EGG_NAMES = List.of("달걀", "계란");
	/** 주재료가 되는 계란 이름(양은 달걀·계란만 판단한다). */
	private static final List<String> EGG_MAIN_NAMES = List.of("달걀", "계란", "메추리알");
	/** 주재료가 되는 가공품 이름(햄·만두·돈가스 같은 단백질 가공품). 재료 사전 가공품과 사용자가 넣은 이름을 함께 본다. */
	private static final List<String> PROCESSED_MAIN_NAMES = List.of("햄", "소시지", "베이컨", "스팸", "만두", "돈가스", "너겟",
			"닭", "새우", "순대", "어묵", "패티", "참치", "맛살");
	private static final List<String> NOODLE_NAMES = List.of("국수", "소면", "중면", "우동", "파스타", "스파게티", "당면", "칼국수");

	private MealPlanMainPortion() {
	}

	/** n인분 한 끼에 주재료로 쓸 최소량(그 냉장고 재료의 단위). 최소량을 정할 수 없는 재료면 비어 있다. */
	public static Optional<BigDecimal> perMeal(FridgeStock stock, int servings) {
		return perServing(stock).map(amount -> amount.multiply(BigDecimal.valueOf(servings)));
	}

	/** 남은 양으로 주재료 n인분 끼니를 몇 번 만들 수 있는지(내림). 최소량을 정할 수 없는 재료면 비어 있다. */
	public static Optional<Integer> mealsPossible(FridgeStock stock, int servings) {
		return perMeal(stock, servings).map(perMeal -> stock.amount().divide(perMeal, 0, RoundingMode.DOWN).intValue());
	}

	/**
	 * 칸이 주재료 n인분 기준을 지키는지. 최소량을 정할 수 있는 냉장고 재료 중 하나라도 n인분 이상이면 지킨 것이다.
	 * 그런 재료를 썼는데 모두 n인분에 못 미치면 어긴 것이다.
	 * <p>
	 * 주재료가 될 수 있는 냉장고 재료(고기·생선·계란·두부·가공품·김치·면)를 하나도 쓰지 않은 칸도 어긴 것이다(12-04 사용자 결정 E2):
	 * 주재료가 떨어진 뒤 "양파볶음(양파 0.5 + 대파 0.1단 + 당근 0.3)"처럼 3인분인데 채소만 쓴 끼니로 일수를 채웠다.
	 * 그런 재료를 썼지만 단위를 바꿀 수 없으면(고기 1팩, 닭다리 4개 등) 양은 판단하지 않고 지킨 것으로 본다. 다른 주재료를
	 * 곁들임으로 적게 써도 마찬가지다: "돼지고기 1팩 + 김치 100g"(3인분)에서 김치 미달 때문에 고기 끼니가 잘리지 않게 한다
	 * (PR #580 리뷰). 그래서 양을 판단한 재료가 모두 n인분에 못 미치고 양을 판단할 수 없는 주재료도 없을 때만 어긴 것이다.
	 *
	 * @param fridgeById 냉장고 재료(id → 재료). 칸 재료의 fridgeIngredientId로 찾는다
	 */
	public static boolean meets(List<SlotIngredient> ingredients, Map<Long, FridgeStock> fridgeById, int servings) {
		boolean unjudgedMain = false;
		for (SlotIngredient ingredient : ingredients) {
			FridgeStock stock = ingredient.fridgeIngredientId() == null ? null
					: fridgeById.get(ingredient.fridgeIngredientId());
			if (stock == null || ingredient.amount() == null) {
				continue;
			}
			Optional<BigDecimal> perMeal = perMeal(stock, servings);
			Optional<BigDecimal> used = UnitConversion.convert(ingredient.amount(), ingredient.unit(), stock.unit());
			if (perMeal.isPresent() && used.isPresent()) {
				if (used.get().compareTo(perMeal.get()) >= 0) {
					return true;
				}
			} else if (isMainKind(stock)) {
				unjudgedMain = true;
			}
		}
		return unjudgedMain;
	}

	/**
	 * 주재료가 될 수 있는 냉장고 재료인지(양을 판단할 수 없는 단위여도): 고기·생선·두부콩, 계란, 단백질 가공품(햄·만두·어묵 등),
	 * 김치, 면. 채소·과일·곡물·양념·유제품·반찬(김치 제외)·그 밖의 가공품(냉동야채·즉석밥 등)은 아니다.
	 */
	static boolean isMainKind(FridgeStock stock) {
		IngredientCategoryCode category = stock.categoryCode();
		String name = stock.name();
		return MAIN_KINDS.contains(category) || (category == null && containsAny(name, MEAT_NAMES))
				|| containsAny(name, EGG_MAIN_NAMES) || name.contains("두부") || name.contains("김치")
				|| containsAny(name, NOODLE_NAMES)
				|| (category == IngredientCategoryCode.PROCESSED && containsAny(name, PROCESSED_MAIN_NAMES));
	}

	private static Optional<BigDecimal> perServing(FridgeStock stock) {
		String name = stock.name();
		IngredientUnit unit = stock.unit();
		if (isMeatOrFish(stock)) {
			return byWeight(MEAT_FISH_G, unit);
		}
		if (containsAny(name, EGG_NAMES)) {
			return unit == IngredientUnit.EA ? Optional.of(EGG_EA) : Optional.empty();
		}
		if (name.contains("두부")) {
			return unit == IngredientUnit.EA || unit == IngredientUnit.PACK ? Optional.of(TOFU_EA) : Optional.empty();
		}
		if (name.contains("김치")) {
			return byWeight(KIMCHI_G, unit);
		}
		if (containsAny(name, NOODLE_NAMES)) {
			return byWeight(NOODLE_G, unit);
		}
		return Optional.empty();
	}

	private static boolean isMeatOrFish(FridgeStock stock) {
		if (stock.categoryCode() != null) {
			return MEAT_FISH.contains(stock.categoryCode());
		}
		return containsAny(stock.name(), MEAT_NAMES);
	}

	private static Optional<BigDecimal> byWeight(BigDecimal grams, IngredientUnit unit) {
		return switch (unit) {
			case G -> Optional.of(grams);
			case KG -> Optional.of(grams.divide(G_PER_KG));
			default -> Optional.empty();
		};
	}

	private static boolean containsAny(String name, List<String> words) {
		return words.stream().anyMatch(name::contains);
	}
}
