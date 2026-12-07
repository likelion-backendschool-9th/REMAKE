package com.remake.cart.domain;

import java.math.BigDecimal;

import com.remake.ingredient.domain.IngredientUnit;
import com.remake.recipe.domain.RecipeUnit;
import com.remake.recipe.domain.UnitConversion;

/** 신규 담기에서만 사용하는 환산. 저장된 잔량을 읽거나 옮길 때 호출하지 않는다(#632). */
public record CartAdditionQuantity(BigDecimal amount, RecipeUnit unit, boolean approximate) {
	public static CartAdditionQuantity from(BigDecimal amount, RecipeUnit unit, IngredientUnit catalogUnit,
			BigDecimal gramsPerMl) {
		CartItem.validateAmount(amount);
		// 환산표가 없는 재료·사전 미등록 재료는 현행 담기 규칙을 유지한다(#632 합의).
		if (catalogUnit != null && gramsPerMl != null) {
			var converted = UnitConversion.convertWithGramsPerMl(amount, unit, catalogUnit, gramsPerMl);
			if (converted.isPresent()) {
				var result = converted.get();
				CartItem.validateAmount(result.amount());
				return new CartAdditionQuantity(result.amount(), UnitConversion.asRecipeUnit(catalogUnit),
						result.approximate());
			}
		}
		var existing = CartFridgeQuantity.from(amount, unit);
		return new CartAdditionQuantity(existing.amount(), UnitConversion.asRecipeUnit(existing.unit()), false);
	}
}
