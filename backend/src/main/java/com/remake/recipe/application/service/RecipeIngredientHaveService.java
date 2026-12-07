package com.remake.recipe.application.service;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.ingredient.application.port.in.GetFridgeUseCase;
import com.remake.recipe.application.port.in.GetRecipeIngredientHaveUseCase;
import com.remake.recipe.domain.Recipe;

import lombok.RequiredArgsConstructor;

/** 레시피 재료 보유 여부. 판정 규칙은 공유 레시피 상세(API 52, SharedRecipeQueryService)와 같게 유지한다. */
@Service
@RequiredArgsConstructor
class RecipeIngredientHaveService implements GetRecipeIngredientHaveUseCase {

	// #158: 물만 냉장고에 등록하지 않아도 항상 보유한 것으로 본다.
	private static final String WATER = "물";

	private final GetFridgeUseCase getFridgeUseCase;

	@Override
	@Transactional(readOnly = true)
	public List<Boolean> getHaveFlags(Long userId, Recipe recipe) {
		// ERD의 이름 비교 규칙. 소비기한이 지난 재료는 보유로 보지 않는다.
		Set<String> ownedNames = getFridgeUseCase.getFridgeIngredients(userId, null, null, null).stream()
				.filter(i -> i.dDay() >= 0)
				.map(i -> i.ingredient().name()).collect(Collectors.toSet());
		return recipe.ingredients().stream()
				.map(i -> WATER.equals(i.name()) || ownedNames.contains(i.name()))
				.toList();
	}
}
