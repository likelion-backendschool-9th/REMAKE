package com.remake.mealplan.application.service;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.remake.mealplan.application.port.out.LoadMealPlanCombinationRulesPort;
import com.remake.mealplan.domain.AllergenIngredients;
import com.remake.mealplan.domain.FridgeStock;
import com.remake.mealplan.domain.ReferenceRecipe;
import com.remake.share.application.port.in.GetReferenceSharedRecipesUseCase;

import lombok.extern.slf4j.Slf4j;

/**
 * 식단표 생성의 참고 레시피 찾기(#576, 검색 증강 생성).
 * 공유 기능에서 공개 공유 레시피 후보를 누적 저장 수 순으로 읽고, 냉장고 재료와 겹치는 것을 골라 AI 요청에 넣는다.
 * 참고 레시피는 선택 자료라 읽다 실패하거나 겹치는 것이 없으면 빈 목록이고, 식단표 생성은 지금처럼 진행한다.
 * 로그에는 개수만 남긴다(재료 이름·제목 없음).
 */
@Slf4j
@Component
class MealPlanReferenceRecipeFinder {

	/** 공유 기능에서 읽을 후보 수(누적 저장 수 상위) */
	static final int CANDIDATES = 30;
	/** AI 요청에 넣을 참고 레시피 수(최대) */
	static final int MAX_REFERENCES = 3;

	private final GetReferenceSharedRecipesUseCase getReferenceSharedRecipesUseCase;
	private final LoadMealPlanCombinationRulesPort combinationRulesPort;
	private final boolean enabled;

	MealPlanReferenceRecipeFinder(GetReferenceSharedRecipesUseCase getReferenceSharedRecipesUseCase,
			LoadMealPlanCombinationRulesPort combinationRulesPort,
			@Value("${remake.meal-plan.reference-recipes.enabled:true}") boolean enabled) {
		this.getReferenceSharedRecipesUseCase = getReferenceSharedRecipesUseCase;
		this.combinationRulesPort = combinationRulesPort;
		this.enabled = enabled;
	}

	List<ReferenceRecipe> find(List<FridgeStock> available, AllergenIngredients allergens, Long mealPlanId) {
		if (!enabled) {
			return List.of();
		}
		List<ReferenceRecipe> candidates;
		try {
			candidates = getReferenceSharedRecipesUseCase.getReferenceRecipes(CANDIDATES).stream()
					.map(recipe -> new ReferenceRecipe(recipe.title(), recipe.ingredientNames()))
					.toList();
		} catch (RuntimeException e) {
			log.warn("식단표 참고 레시피를 읽지 못해 참고 없이 만듭니다: mealPlanId={}", mealPlanId, e);
			return List.of();
		}
		List<ReferenceRecipe> selected = ReferenceRecipe.select(candidates,
				available.stream().map(FridgeStock::name).toList(), combinationRulesPort.load(), allergens,
				MAX_REFERENCES);
		log.info("식단표 참고 레시피 {}개(후보 {}개): mealPlanId={}", selected.size(), candidates.size(), mealPlanId);
		return selected;
	}
}
