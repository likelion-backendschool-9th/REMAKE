package com.remake.mealplan.application.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.remake.ingredient.application.port.in.GetFridgeUseCase;
import com.remake.ingredient.application.port.in.GetIngredientVolumeWeightUseCase;
import com.remake.ingredient.domain.FridgeIngredient;
import com.remake.ingredient.domain.Ingredient;
import com.remake.mealplan.domain.AllocatedSlot;
import com.remake.mealplan.application.port.out.LoadMealPlanCombinationRulesPort;
import com.remake.mealplan.domain.FridgeStock;
import com.remake.mealplan.domain.MealPlanIngredientNames;
import com.remake.mealplan.domain.MealPlanSeasoningDensity;
import com.remake.mealplan.domain.MealPlanSlot;
import com.remake.mealplan.domain.SlotIngredient;
import com.remake.mealplan.domain.StockLedger;
import com.remake.recipe.application.port.in.GetRecipeIngredientsUseCase;
import com.remake.recipe.application.port.in.RecipeIngredientLine;

import lombok.RequiredArgsConstructor;

/**
 * 식단표 요리 고르기에 쓸 냉장고 재료와 장부. 식단표 생성 작업(API 38)과 식단 칸 교체(API 42)가 같은 기준을 쓴다.
 * 냉장고 양에서 남는 칸들(요리 안 한 칸)이 쓰기로 한 양을 뺀다(StockLedger).
 */
@Component
@RequiredArgsConstructor
class MealPlanStockReader {

	private final GetFridgeUseCase getFridgeUseCase;
	private final GetRecipeIngredientsUseCase getRecipeIngredientsUseCase;
	private final GetIngredientVolumeWeightUseCase getIngredientVolumeWeightUseCase;
	private final LoadMealPlanCombinationRulesPort combinationRulesPort;

	/**
	 * 냉장고 재료(ACTIVE)와 그 카테고리·g/ml. 양·소비기한이 없는 재료는 계산할 수 없어 뺀다.
	 * g/ml은 냉장고 재료 이름(사전 이름과 같을 때만 찾힘)으로 한 번에 조회한다(#610). 레시피 재료 이름이 아니라 냉장고 이름으로 찾아서
	 * 냉장고에 사전 이름으로 들어 있는 재료는 AI가 쓴 이름과 상관없이 찾는다.
	 * 환산표 값이 없는 기본 양념(소금·설탕·고추장 등)은 식단표 장부용 근사값을 채운다(MealPlanSeasoningDensity, #707 c안).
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
		MealPlanSeasoningDensity density = new MealPlanSeasoningDensity(
				new MealPlanIngredientNames(combinationRulesPort.load()));
		return fridge.stream()
				.map(stock -> gramsPerMl.containsKey(stock.name()) ? stock.withGramsPerMl(gramsPerMl.get(stock.name()))
						: stock)
				.map(density::withFallback)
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

	private static FridgeStock toFridgeStock(FridgeIngredient fridge) {
		Ingredient ingredient = fridge.ingredient();
		return new FridgeStock(ingredient.id(), ingredient.name(), ingredient.amount(), ingredient.unit(),
				ingredient.expirationDate(), fridge.category() == null ? null : fridge.category().code());
	}

	private static SlotIngredient toSlotIngredient(RecipeIngredientLine line) {
		return new SlotIngredient(line.ingredientId(), line.name(), line.amount(), line.unit());
	}
}
