package com.remake.recipe.adapter.in.web;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.IntStream;

import com.remake.recipe.application.port.in.GetRecipeUseCase.RecipeDetail;
import com.remake.recipe.domain.Recipe;
import com.remake.recipe.domain.RecipeIngredient;
import com.remake.recipe.domain.RecipeUnit;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 레시피 상세 모양(API 28·29·30). { id, title, servings, cookMinutes, tips, ingredients: [{ name, amount, unit, have }],
 * steps: [{ stepNo, content }], saved, favorite, shareable }.
 * 생성·다시 받기 직후에는 저장 전이라 saved·favorite가 false이고, 방금 만든 내 레시피라 shareable은 true다.
 */
public record RecipeDetailResponse(
		Long id,
		String title,
		int servings,
		int cookMinutes,
		@Schema(nullable = true) String tips,
		List<Ingredient> ingredients,
		List<Step> steps,
		boolean saved,
		boolean favorite,
		boolean shareable) {

	/**
	 * @param amount null이면 "약간"
	 * @param have   지금 내 냉장고에 있음(공유 레시피 상세 API 52와 같은 규칙). false면 화면에서 빨간 테두리.
	 *               생성·다시 받기(API 28·29)에서 보유 여부 조회가 실패하면 null(모름)이다. 상세(API 30)는 항상 값이 있다.
	 */
	@Schema(name = "RecipeDetailIngredient")
	public record Ingredient(String name, @Schema(nullable = true) BigDecimal amount, RecipeUnit unit,
			@Schema(nullable = true) Boolean have) {
	}

	@Schema(name = "RecipeDetailStep")
	public record Step(int stepNo, String content) {
	}

	/** @param have recipe.ingredients()와 같은 순서의 보유 여부. null이면 모든 재료의 have가 null이다 */
	static RecipeDetailResponse from(RecipeDetail detail, List<Boolean> have) {
		return of(detail.recipe(), have, detail.saved(), detail.favorite(), detail.shareable());
	}

	/** 방금 만든 레시피(생성·다시 받기). 아직 저장하지 않았다. */
	static RecipeDetailResponse from(Recipe recipe, List<Boolean> have) {
		return of(recipe, have, false, false, true);
	}

	private static RecipeDetailResponse of(Recipe recipe, List<Boolean> have, boolean saved, boolean favorite,
			boolean shareable) {
		List<String> steps = recipe.steps();
		List<RecipeIngredient> lines = recipe.ingredients();
		return new RecipeDetailResponse(recipe.id(), recipe.title(), recipe.servings(), recipe.cookMinutes(),
				recipe.tips(),
				IntStream.range(0, lines.size())
						.mapToObj(i -> new Ingredient(lines.get(i).name(), lines.get(i).amount(), lines.get(i).unit(),
								have == null ? null : have.get(i)))
						.toList(),
				IntStream.range(0, steps.size()).mapToObj(i -> new Step(i + 1, steps.get(i))).toList(),
				saved, favorite, shareable);
	}
}
