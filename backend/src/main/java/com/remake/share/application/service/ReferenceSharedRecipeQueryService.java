package com.remake.share.application.service;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.global.error.BusinessException;
import com.remake.recipe.application.port.in.GetRecipeForSharingUseCase;
import com.remake.recipe.domain.Recipe;
import com.remake.recipe.domain.RecipeIngredient;
import com.remake.share.application.port.in.GetReferenceSharedRecipesUseCase;
import com.remake.share.application.port.in.ReferenceSharedRecipe;
import com.remake.share.application.port.out.LoadReferenceSharedRecipePort;
import com.remake.share.application.port.out.LoadReferenceSharedRecipePort.PopularRecipe;

import lombok.RequiredArgsConstructor;

/**
 * 식단표 생성이 참고할 공개 공유 레시피(#576). 공개 여부는 여기서 정하고(VISIBLE 글만), 원본 내용은 레시피 기능에서 읽는다.
 * 원본을 읽을 수 없는 레시피는 건너뛴다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class ReferenceSharedRecipeQueryService implements GetReferenceSharedRecipesUseCase {

	private final LoadReferenceSharedRecipePort port;
	private final GetRecipeForSharingUseCase recipes;

	@Override
	public List<ReferenceSharedRecipe> getReferenceRecipes(int limit) {
		if (limit <= 0) {
			return List.of();
		}
		return port.popularRecipes(limit).stream()
				.map(this::load)
				.flatMap(Optional::stream)
				.toList();
	}

	private Optional<ReferenceSharedRecipe> load(PopularRecipe popular) {
		Recipe recipe;
		try {
			recipe = recipes.getSharedContent(popular.recipeId());
		} catch (BusinessException e) {
			return Optional.empty();
		}
		List<String> names = recipe.ingredients().stream().map(RecipeIngredient::name).toList();
		return Optional.of(new ReferenceSharedRecipe(recipe.id(), recipe.title(), names, recipe.cookMinutes(),
				popular.saveCount()));
	}
}
