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

	/**
	 * 저장할 단위. 기본값으로 정한 단위(DEFAULT)이고 화면이 단위(confirmedUnit)를 보냈으면 그 단위,
	 * 아니면 서버가 정한 단위다(#642, #588 결정). 사전에서 찾은 단위는 사용자가 바꿀 수 없으니
	 * 호출한 쪽이 이 값과 confirmedUnit이 다르면 거절한다.
	 */
	public IngredientUnit unitToSave(IngredientUnit confirmedUnit) {
		return isDefault() && confirmedUnit != null ? confirmedUnit : unit;
	}
}
