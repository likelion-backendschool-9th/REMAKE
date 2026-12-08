package com.remake.ingredient.adapter.in.web;

import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.IngredientUnitSource;
import com.remake.ingredient.domain.ResolvedIngredientUnit;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 재료명에 맞는 단위 응답(API 14). enum은 이름 그대로(BUNCH) 나간다.
 * unitSource는 DEFAULT(사전에 없어 기본값 EA로 정함)일 때만 화면이 단위 선택을 연다(#642, #588 결정).
 * imageUrl은 사전 이름과 정확히 같을 때의 재료 이미지이고, 없으면 null이라 화면이 카테고리 이미지를 쓴다.
 */
public record IngredientUnitResponse(IngredientUnit unit, IngredientUnitSource unitSource,
		@Schema(nullable = true) String imageUrl) {

	static IngredientUnitResponse from(ResolvedIngredientUnit resolved, String imageUrl) {
		return new IngredientUnitResponse(resolved.unit(), resolved.source(), imageUrl);
	}
}
