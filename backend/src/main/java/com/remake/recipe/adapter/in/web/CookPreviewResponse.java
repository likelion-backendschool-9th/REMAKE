package com.remake.recipe.adapter.in.web;

import java.math.BigDecimal;
import java.util.List;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.recipe.application.port.in.CookRecipeUseCase.PreviewItem;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 요리 후 차감 미리보기(API 31). { items: [{ ingredientId, name, categoryCode, imageUrl, amount, unit, remainingAmount, approximate }] }.
 * amount·unit은 냉장고 단위다. amount가 null이면 단위를 바꿀 수 없어 서버가 양을 정하지 못한 것이라 사용자가 직접 정한다.
 * approximate가 true면 재료 계량 환산표(#610)로 부피↔무게를 근사 환산한 양이다.
 */
public record CookPreviewResponse(List<Item> items) {

	@Schema(name = "CookPreviewItem")
	public record Item(Long ingredientId, String name, IngredientCategoryCode categoryCode, String imageUrl,
			@Schema(nullable = true) BigDecimal amount, IngredientUnit unit, BigDecimal remainingAmount,
			@Schema(description = "재료 계량 환산표로 부피↔무게를 근사 환산한 양인지 여부") boolean approximate) {
	}

	static CookPreviewResponse from(List<PreviewItem> items) {
		return new CookPreviewResponse(items.stream()
				.map(i -> new Item(i.ingredientId(), i.name(), i.categoryCode(), i.imageUrl(), i.amount(), i.unit(),
						i.remainingAmount(), i.approximate()))
				.toList());
	}
}
