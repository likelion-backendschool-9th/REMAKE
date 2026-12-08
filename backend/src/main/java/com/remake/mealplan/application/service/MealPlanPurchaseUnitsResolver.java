package com.remake.mealplan.application.service;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.remake.ingredient.application.port.in.ResolveIngredientUnitUseCase;
import com.remake.ingredient.application.port.in.ResolveIngredientUnitUseCase.UnitLookup;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.ResolvedIngredientUnit;
import com.remake.mealplan.application.port.out.LoadMealPlanCombinationRulesPort;
import com.remake.mealplan.domain.MealPlanIngredientNames;
import com.remake.mealplan.domain.MealPlanPurchaseUnits;

import lombok.RequiredArgsConstructor;

/**
 * 살 재료를 장바구니에 담을 단위({@link MealPlanPurchaseUnits}, #707 E2)를 만든다.
 * 후보 요리의 재료 이름을 받아 재료 영역의 단위 결정(ResolveIngredientUnitUseCase.resolveUnits)을 한 번 불러 미리 정해 둔다.
 * 냉장고에 넣을 때와 같은 사전 단위다. 카테고리는 식단표 재료 사전({@link MealPlanIngredientNames#categoryOf})으로 정하고,
 * 사전에 없으면 카테고리 없이 정한다(재료 영역 규칙대로 EA).
 * 미리 정하지 않은 이름·카테고리를 물으면 그 하나만 재료 영역에 다시 묻는다.
 */
@Component
@RequiredArgsConstructor
class MealPlanPurchaseUnitsResolver {

	private final ResolveIngredientUnitUseCase resolveIngredientUnitUseCase;
	private final LoadMealPlanCombinationRulesPort combinationRulesPort;

	/** 이름 목록(빈 이름은 건너뜀, 같은 이름은 한 번)의 단위를 한 번에 정한다. 카테고리는 식단표 재료 사전만 본다. */
	MealPlanPurchaseUnits resolve(Collection<String> names) {
		return resolve(names, new MealPlanIngredientNames(combinationRulesPort.load()));
	}

	/**
	 * 이름 목록의 단위를 한 번에 정한다. 카테고리는 넘겨받은 이름 규칙으로 정한다(요리 목록의 사전 밖 재료 카테고리 표를 함께 쓰려고,
	 * MealPlanComposer).
	 */
	MealPlanPurchaseUnits resolve(Collection<String> names, MealPlanIngredientNames ingredientNames) {
		List<UnitLookup> lookups = names.stream()
				.filter(name -> name != null && !name.isBlank())
				.map(String::strip)
				.distinct()
				.map(name -> new UnitLookup(name, ingredientNames.categoryOf(name).orElse(null)))
				.toList();
		Map<UnitLookup, IngredientUnit> units = new HashMap<>();
		if (!lookups.isEmpty()) {
			List<ResolvedIngredientUnit> resolved = resolveIngredientUnitUseCase.resolveUnits(lookups);
			for (int i = 0; i < lookups.size(); i++) {
				units.put(lookups.get(i), resolved.get(i).unit());
			}
		}
		return (name, categoryCode) -> unitOf(units, name, categoryCode);
	}

	private IngredientUnit unitOf(Map<UnitLookup, IngredientUnit> units, String name,
			IngredientCategoryCode categoryCode) {
		IngredientUnit unit = units.get(new UnitLookup(name.strip(), categoryCode));
		return unit != null ? unit : resolveIngredientUnitUseCase.resolveUnit(name, categoryCode);
	}
}
