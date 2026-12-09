package com.remake.mealplan.application.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import org.springframework.stereotype.Component;

import com.remake.ingredient.application.port.in.GetIngredientVolumeWeightUseCase;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.mealplan.application.port.out.GeneratedMealSlot;
import com.remake.mealplan.application.port.out.LoadMealPlanCombinationRulesPort;
import com.remake.mealplan.application.port.out.LoadMealPlanDishesPort;
import com.remake.mealplan.application.port.out.MealStepsAiPort.MealSteps;
import com.remake.mealplan.application.port.out.MealStepsAiPort.MealStepsRequest;
import com.remake.mealplan.application.port.out.MealStepsAiPort.Slot;
import com.remake.mealplan.domain.AllergenIngredients;
import com.remake.mealplan.domain.FridgeStock;
import com.remake.mealplan.domain.MealPlanDish;
import com.remake.mealplan.domain.MealPlanDishSelector;
import com.remake.mealplan.domain.MealPlanDishSelector.KnownMeal;
import com.remake.mealplan.domain.MealPlanDishSelector.Selected;
import com.remake.mealplan.domain.MealPlanIngredientNames;
import com.remake.mealplan.domain.MealPlanPortions;
import com.remake.mealplan.domain.MealPlanPurchaseUnits;
import com.remake.mealplan.domain.MealPlanSeasoningDensity;
import com.remake.mealplan.domain.MealPlanSeasonings;
import com.remake.mealplan.domain.MealPlanSlot;
import com.remake.mealplan.domain.MealPurpose;
import com.remake.mealplan.domain.MealSlotKey;
import com.remake.mealplan.domain.SlotIngredient;
import com.remake.mealplan.domain.StockLedger;
import com.remake.recipe.application.port.in.GetRecipeIngredientsUseCase;
import com.remake.recipe.application.port.in.GetRecipeListItemsUseCase;
import com.remake.recipe.application.port.in.RecipeIngredientLine;
import com.remake.recipe.application.port.in.RecipeListItem;
import com.remake.recipe.domain.Recipe;
import com.remake.recipe.domain.RecipeUnit;
import com.remake.recipe.domain.UnitConversion;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 식단표 생성(MealPlanGenerationJobService)과 칸 교체(MealSlotReplaceService)가 같이 쓰는 구조2 단계(#707).
 * <ol>
 * <li>고르기 준비({@link #prepare}): 후보(요리 목록 + 공유 레시피), 이름 규칙(사전 + 요리 목록의 사전 밖 재료 카테고리 표),
 * 1인분 양, 살 재료 단위를 모아 고르기를 만든다</li>
 * <li>이미 정해진 칸({@link #knownMeals}): 저장된 칸의 레시피 제목·재료 이름을 반복 비교용으로 읽는다</li>
 * <li>조리법 AI 요청({@link #stepsRequest}, {@link #only}): 고른 칸을 AI에 보낼 모양으로. 다시 부를 때는 빠진 칸만</li>
 * <li>응답 받기({@link #usableSteps}): 요청한 칸이고 단계가 있고 알레르기 양념을 쓰지 않은 것만. 나머지는 빠진 칸으로 본다</li>
 * <li>칸 조립({@link #assemble}): AI 양념을 장부에 붙이고 저장할 칸 모양(GeneratedMealSlot)으로. 조리 시간은 요리 값(Q4)</li>
 * <li>장바구니 줄({@link Kit#cartLine}): 장바구니에 담을 줄이 부피 단위인데 사전 단위가 g·kg이면 장부와 같은 환산값으로 바꾼다</li>
 * </ol>
 * AI를 부르는 것과 다시 부르는 규칙(과부하 쉬기, 작업 제한 시각)은 부르는 서비스가 한다.
 * 재료 카테고리는 고르기·양념 넣기가 넣은 값을 그대로 쓴다(K3). 로그에는 재료 이름을 남기지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class MealPlanComposer {

	private final LoadMealPlanDishesPort dishesPort;
	private final LoadMealPlanCombinationRulesPort combinationRulesPort;
	private final MealPlanDishCandidates dishCandidates;
	private final MealPlanPurchaseUnitsResolver purchaseUnitsResolver;
	private final GetRecipeListItemsUseCase getRecipeListItemsUseCase;
	private final GetRecipeIngredientsUseCase getRecipeIngredientsUseCase;
	private final GetIngredientVolumeWeightUseCase getIngredientVolumeWeightUseCase;

	/** 부피 단위(장바구니로 갈 때 사전 단위가 g·kg이면 바꾸는 단위). */
	private static final Set<RecipeUnit> VOLUME_UNITS = Set.of(RecipeUnit.TBSP, RecipeUnit.TSP, RecipeUnit.CUP,
			RecipeUnit.ML, RecipeUnit.L);

	/** 레시피 재료 양의 정수 자릿수 한도(recipe_ingredients.amount numeric(10,3), RecipeIngredient와 같음). */
	static final int AMOUNT_MAX_INTEGER_DIGITS = 7;

	/**
	 * 한 번의 생성·교체에 쓰는 고르기 도구.
	 *
	 * @param cartLine 장바구니에 담을 줄을 담기 전에 바꾸는 것({@link #toCartUnit}). 레시피에 저장하는 줄은 바꾸지 않는다
	 */
	record Kit(MealPlanDishSelector selector, MealPlanIngredientNames names, MealPlanSeasonings seasonings,
			int candidates, UnaryOperator<SlotIngredient> cartLine) {
	}

	/** 저장할 칸들과 양념까지 배정한 장부. */
	record Assembled(List<GeneratedMealSlot> slots, StockLedger ledger) {

		Assembled {
			slots = List.copyOf(slots);
		}
	}

	/**
	 * @param usable 이번에 쓸 수 있는 냉장고 재료(공유 후보를 냉장고와 겹치는 것으로 거를 때 쓴다)
	 */
	Kit prepare(List<FridgeStock> usable) {
		MealPlanIngredientNames names = new MealPlanIngredientNames(combinationRulesPort.load(),
				dishesPort.ingredientCategories());
		List<MealPlanDish> candidates = dishCandidates.load(usable);
		Set<String> ingredientNames = new LinkedHashSet<>(MealPlanIngredientNames.BASIC_SEASONINGS);
		candidates.forEach(dish -> {
			ingredientNames.addAll(dish.required());
			ingredientNames.addAll(dish.side());
		});
		MealPlanPurchaseUnits purchaseUnits = purchaseUnitsResolver.resolve(ingredientNames, names);
		MealPlanDishSelector selector = new MealPlanDishSelector(candidates, names, new MealPlanPortions(names),
				purchaseUnits);
		Map<String, BigDecimal> seasoningTable = getIngredientVolumeWeightUseCase.findGramsPerMl(
				MealPlanIngredientNames.BASIC_SEASONINGS);
		MealPlanSeasoningDensity density = new MealPlanSeasoningDensity(names);
		UnaryOperator<SlotIngredient> cartLine = line -> toCartUnit(line, purchaseUnits,
				name -> Optional.ofNullable(seasoningTable.get(names.canonical(name))).or(() -> density.gramsPerMl(name)));
		return new Kit(selector, names, new MealPlanSeasonings(names), candidates.size(), cartLine);
	}

	/**
	 * 장바구니에 담을 줄(냉장고와 이어지지 않고 양이 있는 줄)이 부피 단위(큰술·작은술·컵·ml·L)인데 그 재료의 사전 단위가 g·kg이면
	 * g/ml로 사전 단위로 바꾼다(#707 12-09). 조리법 AI의 양념 줄(된장 1큰술)이 장바구니에 ml로 담겨 냉장고(g)와 단위가 달라지는 것을 막는다.
	 * g/ml은 장부와 같은 값(계량 환산표, 없으면 MealPlanSeasoningDensity 근사값)이다. 장바구니에는 근사 표시 없이 담긴다
	 * (담기 명령에 그 칸이 없음, 12-09 사용자 결정). 바꿀 수 없거나 g/ml이 없으면 그대로 둔다.
	 */
	static SlotIngredient toCartUnit(SlotIngredient line, MealPlanPurchaseUnits purchaseUnits,
			Function<String, Optional<BigDecimal>> gramsPerMl) {
		if (!line.isShortage() || !VOLUME_UNITS.contains(line.unit())) {
			return line;
		}
		IngredientUnit target = purchaseUnits.unitOf(line.name(), line.categoryCode());
		if (target != IngredientUnit.G && target != IngredientUnit.KG) {
			return line;
		}
		return gramsPerMl.apply(line.name())
				.flatMap(value -> UnitConversion.convertWithGramsPerMl(line.amount(), line.unit(), target, value))
				.map(converted -> new SlotIngredient(null, line.name(), converted.amount(),
						UnitConversion.asRecipeUnit(target), line.categoryCode()))
				.orElse(line);
	}

	/** 저장된 칸들을 반복 비교용으로 읽는다(제목과 재료 이름). 레시피를 못 찾은 칸은 뺀다. */
	List<KnownMeal> knownMeals(Long userId, List<MealPlanSlot> slots) {
		if (slots.isEmpty()) {
			return List.of();
		}
		List<Long> recipeIds = slots.stream().map(MealPlanSlot::recipeId).filter(Objects::nonNull).distinct().toList();
		Map<Long, RecipeListItem> titles = getRecipeListItemsUseCase.getListItems(userId, recipeIds);
		Map<Long, List<RecipeIngredientLine>> ingredients = getRecipeIngredientsUseCase.getIngredients(userId,
				recipeIds);
		List<KnownMeal> known = new ArrayList<>();
		for (MealPlanSlot slot : slots) {
			RecipeListItem item = titles.get(slot.recipeId());
			if (item == null || item.title() == null || item.title().isBlank()) {
				continue;
			}
			known.add(new KnownMeal(slot.slotDate(), slot.mealType(), item.title(),
					ingredients.getOrDefault(slot.recipeId(), List.of()).stream()
							.map(RecipeIngredientLine::name)
							.filter(name -> name != null && !name.isBlank())
							.toList()));
		}
		return known;
	}

	/**
	 * 고른 칸들의 조리법 AI 요청.
	 *
	 * @param startDate 1일째(생성은 식단표 시작일, 교체는 그 칸 날짜)
	 * @param fridge    pantry(냉장고에 있는 기본 양념. 알레르기에 걸리는 양념·냉장고 줄은 MealPlanSeasonings.pantry가 뺌)를 정할 냉장고 재료
	 */
	static MealStepsRequest stepsRequest(Kit kit, MealPurpose purpose, int servings, LocalDate startDate,
			List<Selected> selected, AllergenIngredients allergens, List<FridgeStock> fridge) {
		List<Slot> slots = selected.stream()
				.map(s -> new Slot(s.date(), s.mealType(), s.dish().name().strip(), s.dish().minutes(),
						s.ingredients()))
				.toList();
		return new MealStepsRequest(purpose, servings, startDate, slots, allergens.names(),
				kit.seasonings().pantry(fridge, allergens), allowedSeasonings(allergens));
	}

	/**
	 * AI가 쓸 수 있는 기본 양념: BASIC_SEASONINGS에서 알레르기에 걸리는 것(예: 대두·밀 → 간장·된장·고추장)을 뺀 것.
	 * 지시문의 양념 목록과 응답 스키마 enum을 이것으로 만들어, 걸리는 양념은 AI에 "써도 된다"고 알리지 않는다(#707 A1).
	 */
	static List<String> allowedSeasonings(AllergenIngredients allergens) {
		return MealPlanIngredientNames.BASIC_SEASONINGS.stream().filter(name -> !allergens.matches(name)).toList();
	}

	/** 같은 요청에서 keys의 칸만 남긴 요청(빠진 칸 다시 부르기, Q3). */
	static MealStepsRequest only(MealStepsRequest request, Set<MealSlotKey> keys) {
		return new MealStepsRequest(request.purpose(), request.servings(), request.startDate(),
				request.slots().stream().filter(slot -> keys.contains(new MealSlotKey(slot.date(), slot.mealType())))
						.toList(),
				request.avoid(), request.pantry(), request.seasonings());
	}

	/**
	 * AI 응답 중 쓸 수 있는 칸(요청한 칸, 같은 칸이 여러 번이면 쓸 수 있는 것 중 처음 것: 앞의 것이 아래 이유로 버려지면 뒤의 것).
	 * AI가 칸(day·mealType)을 직접 적고 응답 스키마로는 중복을 막을 수 없어서, 같은 칸이 또 오면 개수만 로그에 남긴다.
	 * 아래면 그 응답은 쓰지 않는다. 같은 칸의 다른 응답도 쓸 수 없으면 빠진 칸이 된다.
	 * <ul>
	 * <li>단계가 하나도 없음</li>
	 * <li>양념 줄에 알레르기에 걸리는 기본 양념(예: 대두 → 간장·된장·고추장)을 씀. 걸리는 양념은 지시문·스키마 enum에서 빼고
	 * 보내므로(allowedSeasonings) 드물다. 재료는 서버가 골라 알레르기를 이미 거름</li>
	 * <li>레시피 저장 한도를 넘음: 단계 하나·팁이 1000자 초과(Recipe), 양념 양이 정수 7자리 초과(recipe_ingredients numeric(10,3)).
	 * 저장할 때 처음 걸리면 IllegalArgumentException이라 생성은 INTERNAL_ERROR, 교체는 500이 되므로 여기서 먼저 걸러 다시 부르기를
	 * 탄다(#707 A3, 구조1 GeneratedMealPlanValidator와 같은 한도)</li>
	 * </ul>
	 * 단계·팁 문장에 걸리는 양념 이름이 들어 있는 것은 칸을 버리지 않고 개수만 로그에 남긴다. "간장 없이 소금으로 간한다"처럼
	 * 쓰지 말라는 문장도 글자로는 같아서, 버리면 다시 불러도 같은 칸이 빠져 식단표 전체가 실패할 수 있다(#707 A1).
	 */
	static Map<MealSlotKey, MealSteps> usableSteps(MealStepsRequest request, List<MealSteps> responses,
			AllergenIngredients allergens) {
		Set<MealSlotKey> requested = new LinkedHashSet<>();
		request.slots().forEach(slot -> requested.add(new MealSlotKey(slot.date(), slot.mealType())));
		List<String> blockedSeasonings = MealPlanIngredientNames.BASIC_SEASONINGS.stream()
				.filter(allergens::matches)
				.toList();
		Map<MealSlotKey, MealSteps> usable = new HashMap<>();
		Map<String, Integer> rejected = new TreeMap<>();
		int mentioned = 0;
		int duplicated = 0;
		int unrequested = 0;
		Set<MealSlotKey> seen = new HashSet<>();
		for (MealSteps steps : responses) {
			MealSlotKey key = new MealSlotKey(steps.date(), steps.mealType());
			if (!requested.contains(key)) {
				unrequested++;
				continue;
			}
			if (!seen.add(key)) {
				duplicated++;
			}
			if (usable.containsKey(key)) {
				continue;
			}
			String reason = rejectReason(steps, allergens);
			if (reason != null) {
				rejected.merge(reason, 1, Integer::sum);
				continue;
			}
			if (mentionsBlocked(steps, blockedSeasonings)) {
				mentioned++;
			}
			usable.put(key, steps);
		}
		if (!rejected.isEmpty()) {
			// 이유별 응답 수만 남긴다(단계·팁 내용 없음). 같은 칸의 다른 응답을 썼으면 그 칸은 빠진 칸이 아니다
			log.info("조리법 응답에서 쓰지 않은 응답 {}", rejected);
		}
		if (duplicated > 0 || unrequested > 0) {
			log.info("조리법 응답의 칸 번호 어긋남: 같은 칸이 또 옴 {}개, 요청 안 한 칸 {}개(요청 칸 {}개, 응답 {}개)", duplicated,
					unrequested, requested.size(), responses.size());
		}
		if (mentioned > 0) {
			// 문장 내용은 남기지 않는다(개수만)
			log.info("조리법 단계·팁에 알레르기 양념 이름이 나온 칸 {}개(칸은 씀)", mentioned);
		}
		return usable;
	}

	/** 빠진 칸으로 볼 이유(로그용 짧은 말). 쓸 수 있으면 null. */
	private static String rejectReason(MealSteps steps, AllergenIngredients allergens) {
		if (steps.steps().isEmpty()) {
			return "단계 없음";
		}
		if (steps.seasonings().stream().map(SlotIngredient::name).anyMatch(allergens::matches)) {
			return "알레르기 양념 줄";
		}
		if (steps.steps().stream().anyMatch(step -> step.strip().length() > Recipe.STEP_MAX_LENGTH)) {
			return "단계 너무 김";
		}
		if (steps.tips() != null && steps.tips().strip().length() > Recipe.TIPS_MAX_LENGTH) {
			return "팁 너무 김";
		}
		if (steps.seasonings().stream().map(SlotIngredient::amount).anyMatch(MealPlanComposer::tooLarge)) {
			return "양념 양 너무 큼";
		}
		return null;
	}

	/** 레시피 재료 양 한도(recipe_ingredients.amount numeric(10,3)의 정수 7자리)를 넘으면 true. 양이 없으면 false. */
	static boolean tooLarge(BigDecimal amount) {
		if (amount == null) {
			return false;
		}
		BigDecimal stripped = amount.stripTrailingZeros();
		return stripped.precision() - stripped.scale() > AMOUNT_MAX_INTEGER_DIGITS;
	}

	private static boolean mentionsBlocked(MealSteps steps, List<String> blockedSeasonings) {
		return Stream.concat(steps.steps().stream(), Stream.ofNullable(steps.tips()))
				.anyMatch(text -> blockedSeasonings.stream().anyMatch(text::contains));
	}

	/**
	 * 고른 칸에 조리법을 합쳐 저장할 칸으로 만든다(고른 순서 그대로). 양념은 칸 순서대로 장부에 배정한다.
	 *
	 * @param steps     모든 고른 칸의 조리법(usableSteps 결과). 빠진 칸이 있으면 IllegalArgumentException(부르는 쪽이 먼저 확인)
	 * @param allergens 제외 재료. 양념을 이을 때 이름이 걸리는 냉장고 줄은 쓰지 않는다(#707 B2)
	 */
	static Assembled assemble(Kit kit, List<Selected> selected, Map<MealSlotKey, MealSteps> steps, StockLedger ledger,
			AllergenIngredients allergens) {
		StockLedger current = ledger;
		List<GeneratedMealSlot> slots = new ArrayList<>(selected.size());
		for (Selected s : selected) {
			MealSteps written = steps.get(new MealSlotKey(s.date(), s.mealType()));
			if (written == null) {
				throw new IllegalArgumentException("조리법이 없는 칸이 있습니다: " + s.date() + " " + s.mealType());
			}
			MealPlanSeasonings.Applied applied = kit.seasonings().apply(s.date(), s.ingredients(),
					written.seasonings(), current, allergens);
			current = applied.ledger();
			slots.add(new GeneratedMealSlot(s.date(), s.mealType(), s.dish().name().strip(), s.dish().minutes(),
					written.tips(), applied.ingredients(), written.steps()));
		}
		return new Assembled(slots, current);
	}

	/** 이벤트 shortage_count(K6): 저장하는 칸들에서 장바구니로 갈 줄(냉장고와 이어지지 않고 양이 있고 물이 아님) 수. */
	static int shortageCount(List<GeneratedMealSlot> slots) {
		return (int) slots.stream().flatMap(slot -> slot.ingredients().stream()).filter(SlotIngredient::isShortage)
				.count();
	}
}
