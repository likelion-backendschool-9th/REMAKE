package com.remake.mealplan.application.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.remake.mealplan.application.port.out.LoadMealPlanCombinationRulesPort;
import com.remake.mealplan.application.port.out.LoadMealPlanDishesPort;
import com.remake.mealplan.domain.FridgeStock;
import com.remake.mealplan.domain.MealPlanCombinationRules;
import com.remake.mealplan.domain.MealPlanDish;
import com.remake.mealplan.domain.MealPlanIngredientNames;
import com.remake.mealplan.domain.SharedDishEstimator;
import com.remake.share.application.port.in.GetReferenceSharedRecipesUseCase;
import com.remake.share.application.port.in.ReferenceSharedRecipe;

import lombok.extern.slf4j.Slf4j;

/**
 * 식단표 요리 후보(#707 S5) = 요리 목록 전부 + 공개 공유 레시피 후보. 서버가 이 후보들 가운데 칸마다 하나를 고른다.
 * <ul>
 * <li>공유 레시피는 공유 기능에서 누적 저장 수 순으로 최대 {@link #SHARED_CANDIDATES}개를 읽어 SharedDishEstimator로 바꾼다</li>
 * <li>재료(필수·곁재료) 중 하나 이상이 냉장고 재료와 같은 재료({@link MealPlanIngredientNames#matches})인 것만, 같은 제목은 하나만
 * (저장 수가 많은 것) 넣는다</li>
 * <li>알레르기·목적 거르기는 하지 않는다. 고르기가 요리 목록과 공유 후보 모두에 같은 규칙으로 한다</li>
 * <li>설정({@code remake.meal-plan.reference-recipes.enabled})이 false이거나 공유 레시피를 읽다 실패하면 요리 목록만 돌려준다.
 * 공유 후보는 선택 자료라 식단표 생성을 멈추지 않는다</li>
 * <li>로그에는 개수만 남긴다(제목·재료 이름 없음)</li>
 * </ul>
 */
@Slf4j
@Component
class MealPlanDishCandidates {

	/** 공유 기능에서 읽을 후보 수(누적 저장 수 상위) */
	static final int SHARED_CANDIDATES = 30;

	private final LoadMealPlanDishesPort dishesPort;
	private final GetReferenceSharedRecipesUseCase getReferenceSharedRecipesUseCase;
	private final LoadMealPlanCombinationRulesPort combinationRulesPort;
	private final boolean sharedEnabled;

	MealPlanDishCandidates(LoadMealPlanDishesPort dishesPort,
			GetReferenceSharedRecipesUseCase getReferenceSharedRecipesUseCase,
			LoadMealPlanCombinationRulesPort combinationRulesPort,
			@Value("${remake.meal-plan.reference-recipes.enabled:true}") boolean sharedEnabled) {
		this.dishesPort = dishesPort;
		this.getReferenceSharedRecipesUseCase = getReferenceSharedRecipesUseCase;
		this.combinationRulesPort = combinationRulesPort;
		this.sharedEnabled = sharedEnabled;
	}

	/** 요리 목록(파일 순서) 뒤에 공유 후보(누적 저장 수 순)를 붙인 목록. */
	List<MealPlanDish> load(List<FridgeStock> available) {
		List<MealPlanDish> catalog = dishesPort.load();
		List<MealPlanDish> shared = shared(available);
		List<MealPlanDish> candidates = new ArrayList<>(catalog.size() + shared.size());
		candidates.addAll(catalog);
		candidates.addAll(shared);
		return List.copyOf(candidates);
	}

	private List<MealPlanDish> shared(List<FridgeStock> available) {
		if (!sharedEnabled || available.isEmpty()) {
			return List.of();
		}
		List<ReferenceSharedRecipe> recipes;
		try {
			recipes = getReferenceSharedRecipesUseCase.getReferenceRecipes(SHARED_CANDIDATES);
		} catch (RuntimeException e) {
			log.warn("식단표 공유 레시피 후보를 읽지 못해 요리 목록만 씁니다", e);
			return List.of();
		}
		MealPlanCombinationRules rules = combinationRulesPort.load();
		SharedDishEstimator estimator = new SharedDishEstimator(rules);
		MealPlanIngredientNames names = new MealPlanIngredientNames(rules);
		Set<String> titles = new HashSet<>();
		List<MealPlanDish> dishes = new ArrayList<>();
		for (ReferenceSharedRecipe recipe : recipes) {
			estimator.estimate(recipe.recipeId(), recipe.title(), recipe.ingredientNames(), recipe.cookMinutes(),
					recipe.saveCount())
					.filter(dish -> usesFridge(dish, available, names))
					.filter(dish -> titles.add(dish.name()))
					.ifPresent(dishes::add);
		}
		log.info("식단표 공유 레시피 후보 {}개(읽은 레시피 {}개)", dishes.size(), recipes.size());
		return dishes;
	}

	private static boolean usesFridge(MealPlanDish dish, List<FridgeStock> available, MealPlanIngredientNames names) {
		return Stream.concat(dish.required().stream(), dish.side().stream())
				.anyMatch(ingredient -> available.stream().anyMatch(stock -> names.matches(ingredient, stock.name())));
	}
}
