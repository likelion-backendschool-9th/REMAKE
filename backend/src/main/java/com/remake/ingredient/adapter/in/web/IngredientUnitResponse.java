package com.remake.ingredient.adapter.in.web;

import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.IngredientUnitSource;
import com.remake.ingredient.domain.ResolvedIngredientUnit;

/**
 * 재료명에 맞는 단위 응답(API 14). enum은 이름 그대로(BUNCH) 나간다.
 * unitSource는 DEFAULT(사전에 없어 기본값 EA로 정함)일 때만 화면이 단위 선택을 연다(#642, #588 결정).
 */
public record IngredientUnitResponse(IngredientUnit unit, IngredientUnitSource unitSource) {

	static IngredientUnitResponse from(ResolvedIngredientUnit resolved) {
		return new IngredientUnitResponse(resolved.unit(), resolved.source());
	}
}
