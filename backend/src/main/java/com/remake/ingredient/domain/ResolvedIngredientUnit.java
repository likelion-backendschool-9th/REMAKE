package com.remake.ingredient.domain;

import java.util.Objects;

/** 서버가 재료명으로 정한 단위와 그 단위를 어디서 정했는지(#642) */
public record ResolvedIngredientUnit(IngredientUnit unit, IngredientUnitSource source) {

	public ResolvedIngredientUnit {
		Objects.requireNonNull(unit, "unit");
		Objects.requireNonNull(source, "source");
	}

	public static ResolvedIngredientUnit fromCatalog(IngredientUnit unit) {
		return new ResolvedIngredientUnit(unit, IngredientUnitSource.CATALOG);
	}

	public static ResolvedIngredientUnit defaultUnit() {
		return new ResolvedIngredientUnit(IngredientUnitPolicy.DEFAULT_UNIT, IngredientUnitSource.DEFAULT);
	}

	/** 사전에서 찾지 못해 기본값으로 정한 단위면 true. 이때만 사용자가 고른 단위로 저장할 수 있다(#588) */
	public boolean isDefault() {
		return source == IngredientUnitSource.DEFAULT;
	}
}
