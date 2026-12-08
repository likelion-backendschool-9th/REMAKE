package com.remake.mealplan.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.remake.ingredient.domain.IngredientUnit;
import com.remake.recipe.domain.RecipeUnit;
import com.remake.recipe.domain.UnitConversion;

/**
 * 칸마다 주재료를 서버가 정한다(12-07 식단표 정밀 분석 D4, 식단표 담당 제안).
 * <p>
 * #556부터 서버가 재료마다 주재료 끼니 수(mainMealsPossible)를 계산해 보냈지만, 칸마다 어느 주재료를 쓸지는 AI가 정했다.
 * 12-07 로컬 실측 원문 35개에서 AI가 쓴 칸의 15%가 주재료 없이 채소만 쓴 칸이었고(막은 원인 1위), 그렇게 막힌 원문 17개 중
 * 16개는 그때 주재료가 3끼분 이상 남아 있었다. 다양성 규칙(같은 날 주재료 겹침 피하기, 아침 매일 계란 아님)을 지키려고 채소를
 * 주재료로 쓴 것으로 보인다. 배정을 서버가 하면 AI는 정해 준 주재료로 요리만 만든다. 시제품 실측에서 주재료 없는 칸 15% → 1%,
 * 아침만 고른 식단표 0일 → 7일, 아침 달걀 95% → 41%.
 * <ul>
 * <li>후보: 주재료가 될 수 있는 냉장고 재료({@link MealPlanMainPortion#isMainKind}). 끼니 수는 {@link MealPlanMainPortion#mealsPossible}.
 * 양을 판단할 수 없는 단위(고기 1팩, 닭다리 4개)는 급하지 않으면 그 칸에 같은 날 겹치지 않는 판단 가능한 주재료가 없을 때 쓰고, 끼니 수는
 * 단위 종류별로 어림하며({@link #estimatedMeals}) 양은 AI가 정한다(넘치면 장부가 잡는다). 같은 날 겹침은 그 둘 다 없을 때만 한다.</li>
 * <li>날짜·끼니 순으로 하나씩 고른다: 식단 기간 안에 소비기한이 끝나 매일 써야 다 쓰는 재료 → 어제 같은 끼니와 다른 재료 → 아침이면
 * 계란·두부·햄·소시지 → 이번 식단에서 덜 쓴 재료 → 소비기한이 빠른 재료 → 남은 끼니가 많은 재료. 같은 날에는 되도록 겹치지 않게 한다.
 * 같은 이름의 냉장고 줄(영수증과 직접 등록으로 생긴 달걀 두 줄 등)은 겹침·어제·덜 쓴 횟수를 셀 때 한 재료로 본다.
 * 12-07 로컬 확인: 줄마다 따로 보고 "남은 끼니가 많은 재료"를 먼저 고르니, 기한이 식단보다 뒤인 달걀 15개 줄이 늘 급한 재료로 뽑혀
 * 1인분 7일 점심·저녁 14칸 중 9칸이 달걀이고 같은 날 점심·저녁이 모두 달걀인 날이 생겼다.</li>
 * <li>하루의 끼니를 다 채울 수 없으면 그날부터는 배정하지 않는다(하루 단위 자르기 #78과 같다).</li>
 * <li>양: 칸마다 최소량(1인분 최소량 × 인분)을 주고, 무게 단위 주재료는 남는 양을 배정된 칸에 고르게 더 나눈다(10g 단위 내림,
 * 1인분 {@link #MAX_WEIGHT_PER_SERVING_G}g까지). 다이어트·절약은 더 나누지 않고 남는 양을 곁재료 여분으로 둔다. 계란·두부는 최소량만 주고 남은 양은 곁재료 여분({@link Result#spare})이다.
 * 시제품에서 최소량만 주니 AI가 더 쓰고(두부 0.6 → 0.7모) 다음 칸이 모자랐다.</li>
 * </ul>
 */
public final class MealPlanMainAssignment {

	/** 남는 무게를 더 나눌 때 1인분 상한(g). 지시문 6번 고기·생선 1인분 기준량 위쪽(150g)과 같다. */
	static final BigDecimal MAX_WEIGHT_PER_SERVING_G = BigDecimal.valueOf(150);
	/** 남는 무게를 더 나누는 단위(g). */
	private static final BigDecimal WEIGHT_STEP_G = BigDecimal.TEN;
	private static final BigDecimal G_PER_KG = BigDecimal.valueOf(1000);
	/** 양을 판단할 수 없는 무게·부피 주재료의 끼니 수 어림용 1인분(g). 고기·생선 1인분 최소량과 같다. */
	static final BigDecimal UNJUDGED_G_PER_SERVING = MealPlanMainPortion.MEAT_FISH_G;
	/** 메추리알 1인분 개수(1개 약 10g, 5개 ≈ 달걀 1개 50g). 끼니 수 어림에만 쓴다. */
	static final BigDecimal QUAIL_EGG_EA_PER_SERVING = BigDecimal.valueOf(5);

	/** 칸의 주재료. amount가 null이면 양을 판단할 수 없는 단위(AI가 정한다). amount는 냉장고 재료 단위다. */
	public record Assigned(Long ingredientId, BigDecimal amount) {
	}

	/**
	 * @param slots 칸마다 배정. 없는 칸은 주재료가 남지 않은 칸(그날부터 비운다)
	 * @param spare 양을 판단할 수 있는 주재료마다 배정하고 남은 양(냉장고 재료 단위). 그 안에서는 곁재료로 써도 된다
	 * @param applied 배정을 했는지. false면 배정하지 않은 요청(칸 교체)이다. true인데 slots가 비었으면 첫날부터 주재료가 모자란
	 *                것이라 모든 칸이 주재료가 남지 않은 칸이다. PR #665 리뷰(A9): 전에는 slots·spare가 모두 비었는지로 보아,
	 *                양을 판단할 수 없는 주재료(고기 1팩 = 1끼)만 있어 첫날을 못 채우면 배정하지 않은 요청처럼 AI가 마음대로 만들었다
	 */
	public record Result(Map<MealSlotKey, Assigned> slots, Map<Long, BigDecimal> spare, boolean applied) {

		public Result {
			slots = slots == null ? Map.of() : Map.copyOf(slots);
			spare = spare == null ? Map.of() : Map.copyOf(spare);
		}

		/** 배정하지 않은 요청(칸 교체). */
		public static Result none() {
			return new Result(Map.of(), Map.of(), false);
		}

		/** 배정한 날 수(앞에서부터 이어진 날). */
		public long days() {
			return slots.keySet().stream().map(MealSlotKey::date).distinct().count();
		}

		/**
		 * 배정된 주재료 줄이 배정량보다 많으면 배정량으로 줄인다(냉장고 단위로). 적으면 그대로 둔다(끼니 검사가 최소량을 본다).
		 * 지시문 6번이 조리 단계에는 양념·물만 양을 쓰게 해서, 주재료 줄의 양을 줄여도 단계와 어긋나지 않는다.
		 * <p>
		 * 배정된 냉장고 줄과 이름이 같은 다른 냉장고 줄(영수증과 직접 등록으로 생긴 달걀 두 줄)에 연결된 줄도 배정된 줄로 다시 연결한
		 * 뒤 같은 기준으로 줄인다. 단위를 배정된 줄 단위로 바꿀 수 없으면 그대로 둔다. PR #665 리뷰(A6): 배정은 같은 이름 줄을 한
		 * 재료로 보지만, AI가 다른 줄 id를 쓰거나 이름으로 다시 연결(기한이 가장 빠른 줄)되면 id가 달라 줄지 않았다. 그러면 장부가
		 * 그 줄에서 더 빼서, 뒤에 그 줄이 배정된 칸이 모자라 잘렸다.
		 */
		public List<SlotIngredient> limitMain(MealSlotKey key, List<SlotIngredient> ingredients,
				Map<Long, FridgeStock> fridgeById) {
			Assigned assigned = slots.get(key);
			if (assigned == null || assigned.amount() == null) {
				return ingredients;
			}
			FridgeStock stock = fridgeById.get(assigned.ingredientId());
			if (stock == null) {
				return ingredients;
			}
			List<SlotIngredient> result = new ArrayList<>(ingredients.size());
			for (SlotIngredient ingredient : ingredients) {
				result.add(limitOne(ingredient, assigned, stock, fridgeById));
			}
			return result;
		}

		private static SlotIngredient limitOne(SlotIngredient ingredient, Assigned assigned, FridgeStock stock,
				Map<Long, FridgeStock> fridgeById) {
			if (!ingredient.usesFridge() || !ingredient.isMeasured()) {
				return ingredient;
			}
			boolean sameRow = assigned.ingredientId().equals(ingredient.fridgeIngredientId());
			FridgeStock linked = fridgeById.get(ingredient.fridgeIngredientId());
			if (!sameRow && (linked == null || !linked.name().strip().equals(stock.name().strip()))) {
				return ingredient;
			}
			Optional<BigDecimal> used = UnitConversion.convert(ingredient.amount(), ingredient.unit(), stock.unit());
			if (used.isEmpty()) {
				return ingredient;
			}
			if (used.get().compareTo(assigned.amount()) > 0) {
				return new SlotIngredient(assigned.ingredientId(), ingredient.name(), assigned.amount(),
						UnitConversion.asRecipeUnit(stock.unit()), ingredient.categoryCode());
			}
			return sameRow ? ingredient : ingredient.withFridge(assigned.ingredientId());
		}
	}

	private MealPlanMainAssignment() {
	}

	public static Result assign(MealSchedule schedule, List<FridgeStock> stocks, int servings, MealPurpose purpose) {
		List<Candidate> candidates = new ArrayList<>();
		for (FridgeStock stock : stocks) {
			if (!MealPlanMainPortion.isMainKind(stock) || stock.amount().signum() <= 0) {
				continue;
			}
			Optional<BigDecimal> perMeal = MealPlanMainPortion.perMeal(stock, servings);
			int capacity = perMeal.isPresent()
					? MealPlanMainPortion.mealsPossible(stock, servings).orElse(0)
					: estimatedMeals(stock, servings);
			if (capacity > 0) {
				candidates.add(new Candidate(stock, perMeal.orElse(null), capacity));
			}
		}
		Map<MealSlotKey, Candidate> picked = new LinkedHashMap<>();
		Map<MealType, String> yesterday = new EnumMap<>(MealType.class);
		Map<String, Integer> usedCount = new HashMap<>();
		LocalDate lastDate = schedule.dates().getLast();
		for (LocalDate date : schedule.dates()) {
			Set<String> usedToday = new HashSet<>();
			Map<MealSlotKey, Candidate> day = new LinkedHashMap<>();
			boolean complete = true;
			for (MealType mealType : schedule.mealTypesOn(date)) {
				Candidate pick = pick(candidates, date, lastDate, mealType, usedToday, yesterday.get(mealType), usedCount);
				if (pick == null) {
					complete = false;
					break;
				}
				pick.capacity--;
				usedToday.add(pick.name());
				usedCount.merge(pick.name(), 1, Integer::sum);
				day.put(new MealSlotKey(date, mealType), pick);
			}
			if (!complete) {
				day.values().forEach(candidate -> {
					candidate.capacity++;
					usedCount.merge(candidate.name(), -1, Integer::sum);
				});
				break;
			}
			day.forEach((key, candidate) -> {
				picked.put(key, candidate);
				yesterday.put(key.mealType(), candidate.name());
			});
		}
		return amounts(picked, candidates, servings, purpose);
	}

	/**
	 * 양을 판단할 수 없는 주재료의 끼니 수 어림(최소 1). 양은 AI가 정하고 넘치면 장부가 잡는다.
	 * <ul>
	 * <li>무게·부피(g·kg·ml·L): 1인분 {@link #UNJUDGED_G_PER_SERVING}g(ml은 g으로 봄)으로 나눠 내림. 냉동만두 500g 1인분 → 5끼</li>
	 * <li>개수(개·조각): 인분으로 나눠 내림(1인분 1개). 메추리알만 1인분 {@link #QUAIL_EGG_EA_PER_SERVING}개(약 50g, 달걀 1개)</li>
	 * <li>묶음(팩·단·장): 묶음 하나를 1끼로(고기 2팩 → 2끼)</li>
	 * </ul>
	 * PR #665 리뷰(A1): 단위와 인분을 보지 않고 수량의 정수 부분을 끼니 수로 써서 냉동만두 500g이 500끼, 두부 300g이 300끼가
	 * 되었다. 판단할 수 있는 주재료가 떨어진 뒤 모든 칸에 그 재료가 배정되고 noMainLeft도 붙지 않았다.
	 */
	static int estimatedMeals(FridgeStock stock, int servings) {
		BigDecimal n = BigDecimal.valueOf(servings);
		RecipeUnit unit = UnitConversion.asRecipeUnit(stock.unit());
		BigDecimal meals = switch (stock.unit()) {
			case G, KG, ML, L -> stock.amount().multiply(UnitConversion.factorOf(unit))
					.divide(UNJUDGED_G_PER_SERVING.multiply(n), 0, RoundingMode.DOWN);
			case EA, PIECE -> stock.amount().divide(
					(stock.name().contains("메추리알") ? QUAIL_EGG_EA_PER_SERVING : BigDecimal.ONE).multiply(n), 0,
					RoundingMode.DOWN);
			case PACK, BUNCH, SHEET -> stock.amount().setScale(0, RoundingMode.DOWN);
		};
		return Math.max(1, meals.intValue());
	}

	/**
	 * 고르는 단계: 판단할 수 있는 주재료 중 그날 아직 안 쓴 것 → 양을 판단할 수 없는 주재료(스팸 6개 등) 중 그날 아직 안 쓴 것 →
	 * 판단할 수 있는 주재료로 같은 날 겹침 허용 → 판단할 수 없는 주재료로 겹침 허용. 같은 날 겹침은 다른 주재료가 정말 없을 때만 한다.
	 * 12-07 로컬 확인: 겹침 허용을 판단 불가 주재료보다 먼저 두니, 햄이 떨어진 날 스팸이 있는데도 국수를 하루 세 번, 그다음 날은
	 * 스팸만 세 번 배정했다.
	 * <p>
	 * 급한 재료(urgent)는 양을 판단할 수 없어도 첫 단계에서 같이 고른다. PR #665 리뷰(A3): 단계를 먼저 나누니 소비기한
	 * 정렬이 단계 안에서만 적용되어, 닭가슴살 1000g이 떨어질 때까지 내일까지인 삼겹살 1팩이 배정되지 못했다.
	 */
	private static Candidate pick(List<Candidate> candidates, LocalDate date, LocalDate lastDate, MealType mealType,
			Set<String> usedToday, String sameMealYesterday, Map<String, Integer> usedCount) {
		for (boolean distinctToday : List.of(true, false)) {
			for (boolean judged : List.of(true, false)) {
				Optional<Candidate> pick = candidates.stream()
						.filter(candidate -> judged
								? candidate.perMeal != null || candidate.urgent(date, lastDate)
								: candidate.perMeal == null)
						.filter(candidate -> candidate.capacity > 0)
						.filter(candidate -> !candidate.stock.expirationDate().isBefore(date))
						.filter(candidate -> !distinctToday || !usedToday.contains(candidate.name()))
						.min(Comparator
								.comparing((Candidate candidate) -> !candidate.urgent(date, lastDate))
								.thenComparing(candidate -> candidate.name().equals(sameMealYesterday))
								.thenComparing(candidate -> mealType == MealType.BREAKFAST && !candidate.breakfastFriendly())
								.thenComparing(candidate -> usedCount.getOrDefault(candidate.name(), 0))
								.thenComparing(candidate -> candidate.stock.expirationDate())
								.thenComparing(candidate -> -candidate.capacity)
								.thenComparing(candidate -> candidate.stock.ingredientId()));
				if (pick.isPresent()) {
					return pick.get();
				}
			}
		}
		return null;
	}

	/**
	 * 칸마다 양을 정하고(무게 주재료는 남는 양을 고르게 더 나눔, 다이어트·절약은 빼고) 재료마다 남은 양을 계산한다.
	 * PR #665 리뷰(A8): 목적과 상관없이 1인분 150g까지 나눠 다이어트에서 고기가 가장 많아지고, 남는 양이 없어 절약에서도
	 * 다른 칸 곁재료로 쓸 수 없었다. 처음 나눠 준 이유(최소량만 주면 AI가 더 써서 다음 칸이 모자람)는 배정량보다 많이 쓴 줄을
	 * 줄이는 {@link Result#limitMain}이 맡는다.
	 */
	private static Result amounts(Map<MealSlotKey, Candidate> picked, List<Candidate> candidates, int servings,
			MealPurpose purpose) {
		boolean addExtra = purpose != MealPurpose.DIET && purpose != MealPurpose.SAVING;
		Map<Long, Integer> slotCount = new HashMap<>();
		picked.values().forEach(candidate -> slotCount.merge(candidate.stock.ingredientId(), 1, Integer::sum));
		Map<Long, BigDecimal> perSlot = new HashMap<>();
		Map<Long, BigDecimal> spare = new LinkedHashMap<>();
		for (Candidate candidate : candidates) {
			if (candidate.perMeal == null) {
				continue;
			}
			int count = slotCount.getOrDefault(candidate.stock.ingredientId(), 0);
			BigDecimal amount = candidate.perMeal
					.add(count == 0 || !addExtra ? BigDecimal.ZERO : extraPerSlot(candidate, count, servings));
			perSlot.put(candidate.stock.ingredientId(), plain(amount));
			spare.put(candidate.stock.ingredientId(),
					plain(candidate.stock.amount().subtract(amount.multiply(BigDecimal.valueOf(count)))));
		}
		Map<MealSlotKey, Assigned> slots = new LinkedHashMap<>();
		picked.forEach((key, candidate) -> slots.put(key,
				new Assigned(candidate.stock.ingredientId(), perSlot.get(candidate.stock.ingredientId()))));
		return new Result(slots, spare, true);
	}

	/** 무게 단위 주재료만: 남는 양을 칸 수로 나눠 10g 단위로 내리고, 1인분 상한까지만 더한다. 계란·두부(개)는 더하지 않는다. */
	private static BigDecimal extraPerSlot(Candidate candidate, int count, int servings) {
		IngredientUnit unit = candidate.stock.unit();
		if (unit != IngredientUnit.G && unit != IngredientUnit.KG) {
			return BigDecimal.ZERO;
		}
		BigDecimal toGrams = unit == IngredientUnit.KG ? G_PER_KG : BigDecimal.ONE;
		BigDecimal perMealG = candidate.perMeal.multiply(toGrams);
		BigDecimal leftoverG = candidate.stock.amount().multiply(toGrams)
				.subtract(perMealG.multiply(BigDecimal.valueOf(count)));
		BigDecimal capG = MAX_WEIGHT_PER_SERVING_G.multiply(BigDecimal.valueOf(servings)).subtract(perMealG).max(BigDecimal.ZERO);
		BigDecimal extraG = leftoverG.divide(BigDecimal.valueOf(count), 0, RoundingMode.DOWN)
				.divide(WEIGHT_STEP_G, 0, RoundingMode.DOWN).multiply(WEIGHT_STEP_G)
				.min(capG).max(BigDecimal.ZERO);
		return extraG.divide(toGrams);
	}

	/** 끝의 0을 지우되 300이 3E+2가 되지 않게 정수는 소수 자리 0으로 둔다(AI에 보내는 JSON 숫자). */
	private static BigDecimal plain(BigDecimal value) {
		BigDecimal stripped = value.stripTrailingZeros();
		return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
	}

	private static final class Candidate {

		private final FridgeStock stock;
		private final BigDecimal perMeal;
		private int capacity;

		Candidate(FridgeStock stock, BigDecimal perMeal, int capacity) {
			this.stock = stock;
			this.perMeal = perMeal;
			this.capacity = capacity;
		}

		/**
		 * 식단 기간 안에 소비기한이 끝나고, 그때까지 남은 날보다 남은 끼니가 많거나 같으면 매일 써야 다 쓴다.
		 * 기한이 식단 마지막 날보다 뒤인 재료는 급하지 않다(달걀 15개 12-17까지가 7일 식단에서 늘 먼저 뽑히던 것).
		 */
		boolean urgent(LocalDate date, LocalDate lastDate) {
			if (stock.expirationDate().isAfter(lastDate)) {
				return false;
			}
			long daysLeft = ChronoUnit.DAYS.between(date, stock.expirationDate()) + 1;
			return capacity >= daysLeft;
		}

		/** 같은 이름 냉장고 줄(영수증과 직접 등록으로 생긴 달걀 두 줄 등)은 한 재료로 본다. */
		String name() {
			return stock.name().strip();
		}

		boolean breakfastFriendly() {
			String name = stock.name();
			return name.contains("달걀") || name.contains("계란") || name.contains("두부") || name.contains("햄")
					|| name.contains("소시지");
		}
	}
}
