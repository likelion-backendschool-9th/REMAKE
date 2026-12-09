package com.remake.mealplan.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.mealplan.domain.MealPlanDishScore.Profile;
import com.remake.mealplan.domain.MealPlanPortions.Role;
import com.remake.mealplan.domain.MealPlanPortions.Serving;
import com.remake.recipe.domain.RecipeUnit;

/**
 * 식단표 칸마다 요리·재료·양을 고른다(#707 구조2, base.md 5절). AI는 고른 칸의 조리법만 쓴다.
 *
 * <p>칸마다(날짜 순, 아침 → 점심 → 저녁):
 * <ol>
 * <li>거르기: 끼니 → 목적 조건(다이어트 채소 2가지 이상·전·튀김 제외, 고단백 단백질 재료, 간편 조리 시간) → 알레르기(필수 재료에
 * 있으면 요리를 빼고, 곁재료에 있으면 그 곁재료만 빼되 빼고 나서 재료가 3가지 안 되면 요리를 뺌)</li>
 * <li>재료 붙이기: 재료마다 이름이 맞는 냉장고 줄(기한이 빠른 순)에 1인분 × 인원 양을 장부로 배정해 본다({@link StockLedger#reserveSlot}).
 * 필수 재료를 붙일 수 없으면(없음·모자람·그 단위로 양을 정할 수 없음) 요리를 뺀다. 쌀·계란·기본 양념은 예외(쌀·계란은 살 재료,
 * 기본 양념은 "약간"). 곁재료를 붙일 수 없으면 필요량 전체를 사전 단위로 살 재료로 둔다(Q2·E2). 기본이 아닌 양념은 기한만 본다.</li>
 * <li>냉장고 재료를 양 있게 1개 이상(양념 제외) 써야 한다(#78).</li>
 * <li>반복 거르기(다른 후보가 남을 때만): 이미 정해진 칸과 같은 요리, 아침이면 하루 앞뒤 아침과 주된 재료가 겹치는 요리</li>
 * <li>점수({@link MealPlanDishScore}) → 1등과 0.5 안의 후보 중 같은 확률로 하나 → 장부에서 재료를 빼고 다음 칸</li>
 * </ol>
 * 식단표 만들기는 어느 칸에 후보가 하나도 없으면 그날에서 멈춘다(그 전날까지가 만든 일수). 칸 교체는 같은 규칙으로 칸 하나만 고른다.
 * 같은 입력과 씨앗이면 결과가 같다.
 */
public final class MealPlanDishSelector {

	/** 다이어트에서 빼는 유형(전·부침, 튀김). */
	static final Set<String> FRIED_CODES = Set.of("M06", "M07");
	/** 다이어트 채소 최소 가짓수. */
	static final int DIET_MIN_VEGETABLES = 2;
	/** 곁재료를 알레르기로 뺀 뒤 요리에 남아야 하는 재료 수. */
	static final int MIN_INGREDIENTS_AFTER_ALLERGEN = 3;
	/** 칸 교체에서 지금 요리와 비교할 때의 끼니 사이 가중(바로 옆 칸과 같음, MealPlanDishScore.gapWeight(1)). */
	static final double CURRENT_MEAL_WEIGHT = 1;

	private final List<MealPlanDish> dishes;
	private final MealPlanIngredientNames names;
	private final MealPlanPortions portions;
	private final MealPlanPurchaseUnits purchaseUnits;

	public MealPlanDishSelector(List<MealPlanDish> dishes, MealPlanIngredientNames names, MealPlanPortions portions,
			MealPlanPurchaseUnits purchaseUnits) {
		this.dishes = dishes.stream().sorted(Comparator.comparing(MealPlanDish::key)).toList();
		this.names = names;
		this.portions = portions;
		this.purchaseUnits = purchaseUnits;
	}

	/**
	 * 이미 정해진 칸(반복 비교용): 직전 이틀 칸, 기간 안에 남기는 요리 완료 칸, 칸 교체면 같은 식단표의 다른 칸.
	 * 제목으로 후보 요리를 찾으면 그 요리의 유형 코드·주된 재료로, 못 찾으면 재료 이름(쌀·기본 양념 제외)을 주된 재료로 비교한다.
	 */
	public record KnownMeal(LocalDate date, MealType mealType, String title, List<String> ingredientNames) {

		public KnownMeal {
			ingredientNames = ingredientNames == null ? List.of() : List.copyOf(ingredientNames);
		}
	}

	/**
	 * @param known  이미 정해진 칸
	 * @param bought 이미 사기로 한 재료의 기준 이름(칸 교체면 같은 식단표 다른 칸의 살 재료). 사는 재료 종류(B)에 다시 세지 않는다
	 * @param seed   무작위 씨앗(만들기 = 식단표 id, 교체 = 칸 id + 지금 레시피 id)
	 */
	public record Request(MealPurpose purpose, int servings, AllergenIngredients allergens, List<KnownMeal> known,
			Set<String> bought, long seed) {

		public Request {
			if (purpose == null || allergens == null || servings < 1) {
				throw new IllegalArgumentException("목적·알레르기·인원(1 이상)이 필요합니다.");
			}
			known = known == null ? List.of() : List.copyOf(known);
			bought = bought == null ? Set.of() : Set.copyOf(bought);
		}
	}

	/**
	 * 고른 칸.
	 *
	 * @param ingredients 장부에 배정한 재료 줄(냉장고 줄에 붙은 것은 그 id·냉장고 단위, 살 재료는 id 없음·사전 단위, 기본 양념은 "약간")
	 * @param candidates  반복 거르기 뒤 후보 수(로그용)
	 */
	public record Selected(LocalDate date, MealType mealType, MealPlanDish dish, List<SlotIngredient> ingredients,
			double score, int candidates) {

		public Selected {
			ingredients = List.copyOf(ingredients);
		}
	}

	/** 식단표 만들기 결과: 고른 칸, 배정 뒤 장부, 만든 일수(남기는 칸만 있는 날도 센다). */
	public record PlanResult(List<Selected> selected, StockLedger ledger, int days) {

		public PlanResult {
			selected = List.copyOf(selected);
		}
	}

	/** 칸 교체 결과. */
	public record SlotResult(Selected selected, StockLedger ledger) {
	}

	/** 식단표 만들기: schedule의 칸을 날짜 순으로 채운다. 어느 칸에 후보가 없으면 그날에서 멈춘다. */
	public PlanResult selectPlan(MealSchedule schedule, StockLedger ledger, Request request) {
		RandomGenerator random = random(request.seed());
		List<Placed> placed = new ArrayList<>(known(request.known()));
		Set<String> bought = new HashSet<>(request.bought());
		List<Selected> selected = new ArrayList<>();
		StockLedger current = ledger;
		int days = 0;
		for (LocalDate date : schedule.dates()) {
			List<Picked> day = new ArrayList<>();
			StockLedger dayLedger = current;
			List<Placed> dayPlaced = new ArrayList<>(placed);
			Set<String> dayBought = new HashSet<>(bought);
			boolean complete = true;
			for (MealType mealType : schedule.mealTypesOn(date)) {
				Optional<Picked> pick = pick(date, mealType, dayLedger, request, dayPlaced, dayBought, null, random);
				if (pick.isEmpty()) {
					complete = false;
					break;
				}
				Picked p = pick.get();
				day.add(p);
				dayLedger = p.candidate().ledger();
				dayPlaced.add(new Placed(MealPlanDishScore.slotOrder(date, mealType), date, mealType,
						p.candidate().profile(), false));
				dayBought.addAll(p.candidate().newBuys());
			}
			if (!complete) {
				break;
			}
			day.forEach(p -> selected.add(p.selected()));
			current = dayLedger;
			placed = dayPlaced;
			bought = dayBought;
			days++;
		}
		return new PlanResult(selected, current, days);
	}

	/**
	 * 칸 교체: 칸 하나를 같은 규칙으로 고른다. ledger는 이 칸을 뺀 나머지 칸들의 배정량을 이미 뺀 장부다.
	 * <ul>
	 * <li>지금 요리와 제목이 같은 요리는 후보에서 뺀다(다른 후보가 없어도)</li>
	 * <li>지금 요리도 이미 정해진 칸처럼 반복 비교에 넣고, 바로 옆 칸 가중치({@link #CURRENT_MEAL_WEIGHT})를 준다. 그래서 지금 요리와
	 * 같은 요리(같은 유형·주된 재료)는 다른 후보가 있으면 거르고, 비슷한 요리는 반복 감점(R)으로 후순위가 된다(#707 B3).
	 * 요리 목록에 없는 지금 요리는 재료 이름만 주된 재료로 비교한다(이름으로 유형을 짐작하지 않음)</li>
	 * </ul>
	 *
	 * @param current 지금 칸의 요리(제목·재료 이름). 레시피를 못 찾았으면 null(뺄 요리·비교 없음)
	 */
	public Optional<SlotResult> selectSlot(LocalDate date, MealType mealType, StockLedger ledger, Request request,
			KnownMeal current) {
		RandomGenerator random = random(request.seed());
		List<Placed> placed = new ArrayList<>(known(request.known()));
		if (current != null) {
			placed.add(new Placed(MealPlanDishScore.slotOrder(date, mealType), date, mealType, profile(current), true));
		}
		return pick(date, mealType, ledger, request, placed, new HashSet<>(request.bought()),
				current == null ? null : current.title(), random)
				.map(p -> new SlotResult(p.selected(), p.candidate().ledger()));
	}

	/**
	 * 씨앗으로 만든 무작위(같은 씨앗 = 같은 결과). java.util.Random은 씨앗이 가까우면 첫 값이 거의 같아서(후보 2·4개면 늘 같은 자리)
	 * 교체를 거듭해도 두 요리만 오가고, 연속 식단표 id면 첫 칸이 같게 나온다. SplittableRandom은 씨앗을 섞어 첫 값부터 고르게 퍼진다
	 * (#707 A2).
	 */
	static RandomGenerator random(long seed) {
		return new SplittableRandom(seed);
	}

	/**
	 * 이미 정해진 칸.
	 *
	 * @param current 칸 교체에서 바꾸려는 지금 칸. 같은 자리라 끼니 사이 가중이 0이므로 CURRENT_MEAL_WEIGHT를 쓴다
	 */
	private record Placed(long order, LocalDate date, MealType mealType, Profile profile, boolean current) {
	}

	private record Candidate(MealPlanDish dish, List<SlotIngredient> ingredients, StockLedger ledger,
			Set<String> newBuys, Profile profile, int proteins, int fridgeUsed, double urgency) {
	}

	private record Picked(Selected selected, Candidate candidate) {
	}

	private Optional<Picked> pick(LocalDate date, MealType mealType, StockLedger ledger, Request request,
			List<Placed> placed, Set<String> bought, String excludedTitle, RandomGenerator random) {
		List<FridgeStock> usable = ledger.usableOn(date);
		List<Candidate> candidates = new ArrayList<>();
		for (MealPlanDish dish : dishes) {
			if (excludedTitle != null && dish.name().strip().equals(excludedTitle.strip())) {
				continue;
			}
			if (passesFilters(dish, mealType, request.purpose())) {
				build(dish, date, ledger, usable, request, bought).ifPresent(candidates::add);
			}
		}
		if (candidates.isEmpty()) {
			return Optional.empty();
		}
		List<Candidate> kept = withoutRepeats(candidates, date, mealType, placed);
		long order = MealPlanDishScore.slotOrder(date, mealType);
		List<Scored> scored = kept.stream()
				.map(c -> new Scored(c, MealPlanDishScore.score(request.purpose(),
						new MealPlanDishScore.Facts(c.dish().vegetables(), c.proteins(), c.dish().minutes(), mealType,
								c.fridgeUsed(), c.urgency(), c.newBuys().size(), repetition(c.profile(), order, placed)))))
				.toList();
		double best = scored.stream().mapToDouble(Scored::score).max().orElseThrow();
		List<Scored> band = scored.stream().filter(s -> s.score() >= best - MealPlanDishScore.BAND - 1e-9).toList();
		Scored chosen = band.get(random.nextInt(band.size()));
		Candidate c = chosen.candidate();
		return Optional.of(new Picked(new Selected(date, mealType, c.dish(), c.ingredients(), chosen.score(),
				kept.size()), c));
	}

	private record Scored(Candidate candidate, double score) {
	}

	private static boolean passesFilters(MealPlanDish dish, MealType mealType, MealPurpose purpose) {
		if (!dish.meals().contains(mealType)) {
			return false;
		}
		return switch (purpose) {
			case DIET -> dish.vegetables() >= DIET_MIN_VEGETABLES && !FRIED_CODES.contains(dish.code());
			case HIGH_PROTEIN -> dish.protein();
			case SIMPLE -> dish.minutes() <= MealPlanDishScore.simpleLimit(mealType);
			case BALANCED, SAVING -> true;
		};
	}

	/** 요리 하나를 이 칸에 만들 수 있으면 재료 줄·배정 뒤 장부·점수 재료를 만든다. */
	private Optional<Candidate> build(MealPlanDish dish, LocalDate date, StockLedger ledger, List<FridgeStock> usable,
			Request request, Set<String> bought) {
		AllergenIngredients allergens = request.allergens();
		if (dish.required().stream().anyMatch(allergens::matches)) {
			return Optional.empty();
		}
		List<String> sides = dish.side().stream().filter(name -> !allergens.matches(name)).toList();
		if (sides.size() < dish.side().size()
				&& dish.required().size() + sides.size() < MIN_INGREDIENTS_AFTER_ALLERGEN) {
			return Optional.empty();
		}
		Serving serving = new Serving(request.purpose(), request.servings(), dish.isPorridge());
		StockLedger working = ledger;
		List<SlotIngredient> lines = new ArrayList<>();
		Set<String> newBuys = new LinkedHashSet<>();
		Set<String> proteins = new HashSet<>();
		int fridgeUsed = 0;
		boolean measuredFromFridge = false;
		double urgencyMiss = 1;
		for (String name : dish.required()) {
			countProtein(name, proteins);
			if (names.isBasicSeasoning(name)) {
				lines.add(toTaste(name));
				continue;
			}
			Optional<Link> link = link(name, Role.REQUIRED, date, working, usable, serving, allergens);
			if (link.isPresent()) {
				Link l = link.get();
				lines.add(l.line());
				working = l.ledger();
				measuredFromFridge |= l.measured();
				if (!names.isRice(name)) {
					fridgeUsed++;
					urgencyMiss *= 1 - MealPlanDishScore.urgency(l.expirationDate(), date);
				}
			} else if (names.isRice(name) || names.isEgg(name)) {
				lines.add(buy(name, Role.REQUIRED, serving));
			} else {
				return Optional.empty();
			}
		}
		for (String name : sides) {
			countProtein(name, proteins);
			if (names.isBasicSeasoning(name)) {
				lines.add(toTaste(name));
				continue;
			}
			Optional<Link> link = link(name, Role.SIDE, date, working, usable, serving, allergens);
			if (link.isPresent()) {
				Link l = link.get();
				lines.add(l.line());
				working = l.ledger();
				measuredFromFridge |= l.measured();
				if (!names.isRice(name)) {
					fridgeUsed++;
					urgencyMiss *= 1 - 0.5 * MealPlanDishScore.urgency(l.expirationDate(), date);
				}
				continue;
			}
			lines.add(buy(name, Role.SIDE, serving));
			String key = names.canonical(name);
			if (!names.isRice(name) && !names.isEgg(name) && !bought.contains(key)) {
				newBuys.add(key);
			}
		}
		if (!measuredFromFridge) {
			return Optional.empty();
		}
		return Optional.of(new Candidate(dish, lines, working, newBuys, profile(dish),
				proteins.size(), fridgeUsed, 1 - urgencyMiss));
	}

	private void countProtein(String name, Set<String> proteins) {
		if (names.isProtein(name)) {
			proteins.add(names.canonical(name));
		}
	}

	/**
	 * 냉장고 줄에 붙인 재료 하나.
	 *
	 * @param measured 양을 장부에서 뺀 줄인지(양념이 아니고 양이 있음, #78 판단)
	 */
	private record Link(SlotIngredient line, StockLedger ledger, LocalDate expirationDate, boolean measured) {
	}

	/**
	 * 이름이 맞는 냉장고 줄 중 1인분 × 인원 양을 배정할 수 있는 첫 줄. 기본이 아닌 양념은 기한만 본다.
	 * <ul>
	 * <li>이름이 같은 줄을 기한이 빠른 순으로 먼저 다 보고, 그다음 부위 무리로 맞는 줄(삼겹살 → 돼지고기, 같은 카테고리, #746), 마지막에
	 * 포함으로 맞는 줄(같은 카테고리·막는 짝 아님)을 본다(#707 A2)</li>
	 * <li>양념(SEASONING) 줄은 요리 재료 자체가 양념일 때만 붙인다. 소고기에 쇠고기다시다, 토마토에 토마토소스가 "약간"으로 붙지 않게(#707 A1)</li>
	 * </ul>
	 */
	private Optional<Link> link(String name, Role role, LocalDate date, StockLedger ledger, List<FridgeStock> usable,
			Serving serving, AllergenIngredients allergens) {
		boolean seasoningIngredient = names.categoryOf(name).filter(code -> code == IngredientCategoryCode.SEASONING)
				.isPresent();
		Set<FridgeStock> ordered = new LinkedHashSet<>();
		usable.stream().filter(stock -> names.sameName(name, stock.name())).forEach(ordered::add);
		usable.stream().filter(stock -> names.inPartGroup(name, stock.name(), stock.categoryCode()))
				.forEach(ordered::add);
		usable.stream().filter(stock -> names.contains(name, stock.name(), stock.categoryCode())).forEach(ordered::add);
		for (FridgeStock stock : ordered) {
			if (allergens.matches(stock.name())) {
				continue;
			}
			if (stock.categoryCode() == IngredientCategoryCode.SEASONING && !seasoningIngredient) {
				continue;
			}
			IngredientCategoryCode category = stock.categoryCode() != null ? stock.categoryCode()
					: names.categoryOf(name).orElse(null);
			SlotIngredient line;
			boolean measured;
			if (category == IngredientCategoryCode.SEASONING) {
				line = new SlotIngredient(stock.ingredientId(), stock.name(), null, RecipeUnit.TO_TASTE, category);
				measured = false;
			} else {
				Optional<BigDecimal> amount = portions.amount(stock.name(), category, stock.unit(), role, serving);
				if (amount.isEmpty() || amount.get().signum() <= 0) {
					continue;
				}
				line = new SlotIngredient(stock.ingredientId(), stock.name(), amount.get(), recipeUnit(stock.unit()),
						category);
				measured = true;
			}
			Optional<StockLedger> next = ledger.reserveSlot(date, List.of(line));
			if (next.isPresent()) {
				return Optional.of(new Link(line, next.get(), stock.expirationDate(), measured));
			}
		}
		return Optional.empty();
	}

	/** 살 재료 줄: 사전 단위로 1인분 × 인원(정할 수 없으면 "약간"이라 장바구니에 담기지 않는다). */
	private SlotIngredient buy(String name, Role role, Serving serving) {
		IngredientCategoryCode category = names.categoryOf(name).orElse(null);
		IngredientUnit unit = purchaseUnits.unitOf(name, category);
		return portions.amount(name, category, unit, role, serving)
				.filter(amount -> amount.signum() > 0)
				.map(amount -> new SlotIngredient(null, name, amount, recipeUnit(unit), category))
				.orElseGet(() -> new SlotIngredient(null, name, null, RecipeUnit.TO_TASTE, category));
	}

	/** 기본 양념 줄("약간"). 양은 조리법 AI가 정하고 MealPlanSeasonings가 장부에 붙인다. */
	private SlotIngredient toTaste(String name) {
		return new SlotIngredient(null, names.canonical(name), null, RecipeUnit.TO_TASTE,
				IngredientCategoryCode.SEASONING);
	}

	private static RecipeUnit recipeUnit(IngredientUnit unit) {
		return RecipeUnit.valueOf(unit.name());
	}

	/**
	 * 반복 거르기: 다른 후보가 남을 때만 뺀다. 같은 요리 → 아침이면 하루 앞뒤 아침과 주된 재료 겹침.
	 * 후보가 모두 이미 정해진 칸과 같은 요리면(#747) 거르기를 끄지 않고, 같은 날 나온 요리를 먼저 빼고(남을 때만), 그중 나온 횟수가 가장 적은
	 * 요리만 남긴다. 더 오래전에 나온 요리를 먼저 고르는 것은 반복 감점(R)이 맡는다. 겹치지 않는 후보가 있으면 결과는 전과 같다.
	 */
	private List<Candidate> withoutRepeats(List<Candidate> candidates, LocalDate date, MealType mealType,
			List<Placed> placed) {
		List<Candidate> result = candidates.stream().filter(c -> repeats(c, placed, null) == 0).toList();
		if (result.isEmpty()) {
			List<Candidate> notToday = keepIfAny(candidates, c -> repeats(c, placed, date) == 0);
			long fewest = notToday.stream().mapToLong(c -> repeats(c, placed, null)).min().orElseThrow();
			result = notToday.stream().filter(c -> repeats(c, placed, null) == fewest).toList();
		}
		if (mealType == MealType.BREAKFAST) {
			List<Placed> nearBreakfasts = placed.stream()
					.filter(p -> p.mealType() == MealType.BREAKFAST
							&& Math.abs(p.date().toEpochDay() - date.toEpochDay()) == 1)
					.toList();
			result = keepIfAny(result, c -> nearBreakfasts.stream()
					.allMatch(p -> Collections.disjoint(p.profile().main(), c.profile().main())));
		}
		return result;
	}

	/** 이미 정해진 칸 중 이 후보와 같은 요리인 칸 수. date가 있으면 그날 칸만 센다. */
	private static long repeats(Candidate candidate, List<Placed> placed, LocalDate date) {
		return placed.stream()
				.filter(p -> date == null || p.date().equals(date))
				.filter(p -> MealPlanDishScore.sameDish(p.profile(), candidate.profile()))
				.count();
	}

	private static List<Candidate> keepIfAny(List<Candidate> candidates, Predicate<Candidate> keep) {
		List<Candidate> kept = candidates.stream().filter(keep).toList();
		return kept.isEmpty() ? candidates : kept;
	}

	/** R: 앞뒤 여섯 칸 안의 정해진 칸마다 비슷함 × 끼니 사이 가중의 합(최대 1). 칸 교체의 지금 요리는 CURRENT_MEAL_WEIGHT. */
	private static double repetition(Profile profile, long order, List<Placed> placed) {
		double r = 0;
		for (Placed p : placed) {
			double weight = p.current() ? CURRENT_MEAL_WEIGHT
					: MealPlanDishScore.gapWeight((int) Math.max(-100, Math.min(100, order - p.order())));
			r += MealPlanDishScore.similarity(p.profile(), profile) * weight;
		}
		return Math.min(r, 1);
	}

	private List<Placed> known(List<KnownMeal> meals) {
		List<Placed> placed = new ArrayList<>();
		for (KnownMeal meal : meals) {
			placed.add(new Placed(MealPlanDishScore.slotOrder(meal.date(), meal.mealType()), meal.date(),
					meal.mealType(), profile(meal), false));
		}
		return placed;
	}

	/** 정해진 칸의 요리 모양: 제목이 같은 후보 요리가 있으면 그 요리, 없으면 재료 이름(쌀·기본 양념 제외)을 주된 재료로(유형 코드 없음). */
	private Profile profile(KnownMeal meal) {
		return dishes.stream()
				.filter(dish -> dish.name().strip().equals(meal.title().strip()))
				.findFirst()
				.map(this::profile)
				.orElseGet(() -> new Profile(meal.title(), null, main(meal.ingredientNames())));
	}

	private Profile profile(MealPlanDish dish) {
		return new Profile(dish.name(), dish.code(), main(dish.required()));
	}

	/** 주된 재료: 쌀·기본 양념을 뺀 기준 이름. */
	private Set<String> main(List<String> ingredientNames) {
		Set<String> main = new HashSet<>();
		for (String name : ingredientNames) {
			if (!names.isRice(name) && !names.isBasicSeasoning(name)) {
				main.add(names.canonical(name));
			}
		}
		return main;
	}
}
