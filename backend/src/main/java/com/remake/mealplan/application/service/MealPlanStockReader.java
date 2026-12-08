package com.remake.mealplan.application.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.remake.ingredient.application.port.in.GetFridgeUseCase;
import com.remake.ingredient.application.port.in.GetIngredientVolumeWeightUseCase;
import com.remake.ingredient.domain.FridgeIngredient;
import com.remake.ingredient.domain.Ingredient;
import com.remake.mealplan.application.port.out.GeneratedMealSlot;
import com.remake.mealplan.domain.AllocatedSlot;
import com.remake.mealplan.domain.FridgeStock;
import com.remake.mealplan.domain.MealPlanMainPortion;
import com.remake.mealplan.domain.MealPlanSidePortion;
import com.remake.mealplan.domain.MealPlanSlot;
import com.remake.mealplan.domain.SlotIngredient;
import com.remake.mealplan.domain.StockLedger;
import com.remake.recipe.application.port.in.GetRecipeIngredientsUseCase;
import com.remake.recipe.application.port.in.RecipeIngredientLine;
import com.remake.recipe.domain.RecipeUnit;
import com.remake.recipe.domain.UnitConversion;
import com.remake.recipe.domain.UnitConversion.Dimension;

import lombok.RequiredArgsConstructor;

/**
 * 식단표 AI에 보낼 냉장고 재료 계산. 식단표 생성 작업(API 38)과 식단 칸 교체(API 42)가 같은 기준을 쓴다.
 * 냉장고 양에서 남는 칸들(요리 안 한 칸)이 쓰기로 한 양을 뺀다(StockLedger).
 */
@Component
@RequiredArgsConstructor
class MealPlanStockReader {

	/** 개수 단위 맞추기: 한 끼 양의 몇 배까지를 같은 뜻으로 볼지(matchCountUnits). */
	private static final BigDecimal COUNT_UNIT_MATCH_LIMIT = BigDecimal.valueOf(2);
	private static final Set<Dimension> COUNT_DIMENSIONS = Set.of(Dimension.EA, Dimension.PACK, Dimension.BUNCH,
			Dimension.PIECE, Dimension.SHEET);

	private final GetFridgeUseCase getFridgeUseCase;
	private final GetRecipeIngredientsUseCase getRecipeIngredientsUseCase;
	private final GetIngredientVolumeWeightUseCase getIngredientVolumeWeightUseCase;

	/**
	 * 냉장고 재료(ACTIVE)와 그 카테고리·g/ml. 양·소비기한이 없는 재료는 계산할 수 없어 뺀다.
	 * g/ml은 냉장고 재료 이름(사전 이름과 같을 때만 찾힘)으로 한 번에 조회한다(#610). 레시피 재료 이름이 아니라 냉장고 이름으로 찾아서
	 * 냉장고에 사전 이름으로 들어 있는 재료는 AI가 쓴 이름과 상관없이 찾는다.
	 */
	List<FridgeStock> loadFridge(Long userId) {
		List<FridgeStock> fridge = getFridgeUseCase.getFridgeIngredients(userId, null, null, null).stream()
				.filter(item -> item.ingredient().amount() != null && item.ingredient().expirationDate() != null)
				.map(MealPlanStockReader::toFridgeStock)
				.toList();
		if (fridge.isEmpty()) {
			return fridge;
		}
		Map<String, BigDecimal> gramsPerMl = getIngredientVolumeWeightUseCase.findGramsPerMl(
				fridge.stream().map(FridgeStock::name).collect(Collectors.toSet()));
		return fridge.stream()
				.map(stock -> gramsPerMl.containsKey(stock.name()) ? stock.withGramsPerMl(gramsPerMl.get(stock.name()))
						: stock)
				.toList();
	}

	/**
	 * 냉장고 재료에서 남는 칸들의 배정량을 뺀 장부.
	 *
	 * @param remainingSlots 이번 생성·교체 뒤에도 남는 오늘 이후의 칸(덮어써서 지울 칸, 교체할 칸은 뺀다). 요리한 칸은 여기서 거른다
	 */
	StockLedger ledger(Long userId, List<FridgeStock> fridge, List<MealPlanSlot> remainingSlots, LocalDate today) {
		return StockLedger.of(fridge, allocatedSlots(userId, remainingSlots), today);
	}

	/** 레시피가 쓰는 냉장고 재료 id(재료 줄 순서, 중복 없음). 냉장고에 없는 재료 줄은 뺀다. */
	List<Long> fridgeIngredientIds(Long userId, Long recipeId) {
		return getRecipeIngredientsUseCase.getIngredients(userId, List.of(recipeId)).getOrDefault(recipeId, List.of())
				.stream()
				.map(RecipeIngredientLine::ingredientId)
				.filter(Objects::nonNull)
				.distinct()
				.toList();
	}

	/** 요리하지 않은 칸들이 쓰기로 한 재료(그 칸 레시피의 재료 줄). */
	private List<AllocatedSlot> allocatedSlots(Long userId, List<MealPlanSlot> futureSlots) {
		List<MealPlanSlot> uncooked = futureSlots.stream().filter(slot -> !slot.isCooked()).toList();
		Map<Long, List<RecipeIngredientLine>> ingredients = getRecipeIngredientsUseCase.getIngredients(userId,
				uncooked.stream().map(MealPlanSlot::recipeId).distinct().toList());
		return uncooked.stream()
				.map(slot -> new AllocatedSlot(slot.slotDate(),
						ingredients.getOrDefault(slot.recipeId(), List.of()).stream()
								.map(MealPlanStockReader::toSlotIngredient)
								.toList()))
				.toList();
	}

	/** 내 냉장고에 없는 재료 id는 지운다(냉장고에 없는 재료로 본다). 다른 회원의 재료 id가 레시피에 저장되지 않게 한다. */
	static GeneratedMealSlot keepOwnFridgeIds(GeneratedMealSlot slot, List<FridgeStock> fridge) {
		Set<Long> ownIds = fridge.stream().map(FridgeStock::ingredientId).collect(Collectors.toSet());
		List<SlotIngredient> ingredients = slot.ingredients().stream()
				.map(ingredient -> ingredient.usesFridge() && !ownIds.contains(ingredient.fridgeIngredientId())
						? ingredient.withoutFridge()
						: ingredient)
				.toList();
		return new GeneratedMealSlot(slot.date(), slot.mealType(), slot.title(), slot.cookMinutes(), slot.tips(),
				ingredients, slot.steps(), slot.skipped());
	}

	/**
	 * AI가 냉장고 재료를 냉장고 id 없이 "사야 할 재료"로 쓴 줄을 그 냉장고 재료로 다시 연결한다(#91, 11-26 실측: 계란이 넉넉한데
	 * "계란 2개"를 사야 할 재료로 씀). 연결하면 일수 자르기가 남은 양 안에서만 쓰게 하고, 모자라면 그날부터 자른다
	 * (#78: 냉장고 재료가 모자라면 장바구니에 넣지 않는다). 요리 완료 때 냉장고 차감도 된다.
	 * <ul>
	 * <li>양을 셀 수 있는 줄만(꼬집·약간은 배정·장바구니와 상관없다)</li>
	 * <li>이름이 같고(앞뒤 공백 무시), 단위를 그 냉장고 재료 단위로 바꿀 수 있고, 그 칸 날짜까지 쓸 수 있는 냉장고 재료</li>
	 * <li>여럿이면 소비기한이 가장 빠른 것(기한 임박 재료를 먼저 쓰는 규칙과 같다)</li>
	 * </ul>
	 * 부피↔무게는 그 냉장고 재료의 g/ml이 있으면 바꿀 수 있는 것으로 본다(#610, 장부 StockLedger와 같은 기준).
	 * 단위를 바꿀 수 없으면(예: 대파 PIECE vs 냉장고 BUNCH) 연결하지 않는다. 그 줄은 장바구니에도 담지 않는다(MealPlanCartItems).
	 */
	static GeneratedMealSlot relinkFridgeByName(GeneratedMealSlot slot, List<FridgeStock> fridge) {
		List<SlotIngredient> ingredients = slot.ingredients().stream()
				.map(ingredient -> ingredient.usesFridge() || !ingredient.isMeasured()
						? ingredient
						: fridge.stream()
								.filter(stock -> stock.name().strip().equals(ingredient.name().strip()))
								.filter(stock -> !stock.expirationDate().isBefore(slot.date()))
								.filter(stock -> UnitConversion.convertWithGramsPerMl(ingredient.amount(),
										ingredient.unit(), stock.unit(), stock.gramsPerMl()).isPresent())
								.min(Comparator.comparing(FridgeStock::expirationDate))
								.map(stock -> ingredient.withFridge(stock.ingredientId()))
								.orElse(ingredient))
				.toList();
		return new GeneratedMealSlot(slot.date(), slot.mealType(), slot.title(), slot.cookMinutes(), slot.tips(),
				ingredients, slot.steps(), slot.skipped());
	}

	/**
	 * 냉장고 재료에 연결된 줄을 AI가 단(BUNCH)으로 잘못 썼으면(냉장고 애호박 EA, 레시피 "애호박 0.6BUNCH") 같은 수를 냉장고 단위로
	 * 읽는다(12-07 정밀 분석). 개수 단위끼리는 환산할 수 없어 장부(StockLedger)가 그 칸이 재료를 통째로 쓴 것으로 보고 다음 칸에서
	 * "남은 양 0"으로 잘랐다. 12-07 로컬 실측 원문 73개에서 냉장고 EA 채소(애호박·당근·파프리카·양배추)를 BUNCH로 쓴 줄이 34줄,
	 * 그 때문에 처음 잘린 원문이 기준 35개 중 5개였다. 대파(BUNCH) 옆의 "곁재료 한 끼 양" 숫자를 옮기며 단위를 섞은 것으로 보인다.
	 * <ul>
	 * <li>AI가 단(BUNCH)으로 썼고 냉장고는 단이 아닌 개수 단위(개·팩·쪽·장)일 때만 고친다. 실측 34줄이 모두 이 경우였다.
	 * 다른 개수 단위끼리(냉장고 표고버섯 1팩에 "표고버섯 2개")는 숫자가 그 단위로 맞게 쓰인 것일 수 있어 고치지 않는다
	 * (PR #665 리뷰: 2개를 2팩으로 읽어 남은 1팩보다 많아져 잘렸다). 1팩에 몇 개인지는 알 수 없으므로 지금처럼 통째로 쓴 것으로 본다.
	 * 무게·부피와 개수(양배추 EA ↔ 100G)도 지금처럼 둔다.</li>
	 * <li>양이 그 재료의 n인분 한 끼 양(곁재료 MealPlanSidePortion, 없으면 주재료 MealPlanMainPortion)의 2배 이하일 때만 고친다.
	 * "대파 1EA"(한 대)를 "대파 1BUNCH"(한 단)로 읽으면 열 배가 되므로, 한 끼 양과 크게 다른 수는 단위가 다른 뜻으로 보고 둔다.
	 * 한 끼 양을 정할 수 없는 재료도 둔다.</li>
	 * </ul>
	 * 단위 환산이 아니라 AI가 잘못 적은 단위를 바로잡는 것이다(숫자는 그대로, 환산표 없음). 바로잡은 뒤의 계산은 장부·요리 차감·
	 * 장바구니 모두 UnitConversion이 한다(PR #665 리뷰 B1).
	 * 고친 단위는 저장되는 레시피에도 남는다("애호박 0.6단" → "애호박 0.6개"). 고치지 않은 줄은 지금처럼 통째로 쓴 것으로 본다.
	 * 고친 양이 남은 양보다 많으면 통째로 쓸 때와 달리 그 칸에서 잘린다(한 끼 양 2배 이하라 드물다).
	 */
	static GeneratedMealSlot matchCountUnits(GeneratedMealSlot slot, List<FridgeStock> fridge, int servings) {
		Map<Long, FridgeStock> fridgeById = fridge.stream()
				.collect(Collectors.toMap(FridgeStock::ingredientId, stock -> stock, (first, second) -> first));
		return slot.withIngredients(slot.ingredients().stream()
				.map(ingredient -> ingredient.usesFridge()
						? matchCountUnit(ingredient, fridgeById.get(ingredient.fridgeIngredientId()), servings)
						: ingredient)
				.toList());
	}

	private static SlotIngredient matchCountUnit(SlotIngredient ingredient, FridgeStock stock, int servings) {
		if (stock == null || !ingredient.isMeasured()) {
			return ingredient;
		}
		RecipeUnit fridgeUnit = UnitConversion.asRecipeUnit(stock.unit());
		if (ingredient.unit() != RecipeUnit.BUNCH || fridgeUnit == RecipeUnit.BUNCH || !isCountUnit(fridgeUnit)) {
			return ingredient;
		}
		Optional<BigDecimal> perMeal = MealPlanSidePortion.perMeal(stock, servings)
				.or(() -> MealPlanMainPortion.perMeal(stock, servings));
		if (perMeal.isEmpty() || ingredient.amount().compareTo(perMeal.get().multiply(COUNT_UNIT_MATCH_LIMIT)) > 0) {
			return ingredient;
		}
		return new SlotIngredient(ingredient.fridgeIngredientId(), ingredient.name(), ingredient.amount(), fridgeUnit,
				ingredient.categoryCode());
	}

	private static boolean isCountUnit(RecipeUnit unit) {
		return UnitConversion.dimensionOf(unit).filter(COUNT_DIMENSIONS::contains).isPresent();
	}

	/** AI 응답 칸 정리: 다른 회원 재료 id 지우기 → 이름이 같은 냉장고 재료로 다시 연결하기 → 개수 단위 맞추기. */
	static GeneratedMealSlot normalizeFridgeLinks(GeneratedMealSlot slot, List<FridgeStock> fridge, int servings) {
		return matchCountUnits(relinkFridgeByName(keepOwnFridgeIds(slot, fridge), fridge), fridge, servings);
	}

	private static FridgeStock toFridgeStock(FridgeIngredient fridge) {
		Ingredient ingredient = fridge.ingredient();
		return new FridgeStock(ingredient.id(), ingredient.name(), ingredient.amount(), ingredient.unit(),
				ingredient.expirationDate(), fridge.category() == null ? null : fridge.category().code());
	}

	private static SlotIngredient toSlotIngredient(RecipeIngredientLine line) {
		return new SlotIngredient(line.ingredientId(), line.name(), line.amount(), line.unit());
	}
}
