package com.remake.cart.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.remake.ingredient.domain.IngredientUnit;
import com.remake.recipe.domain.RecipeUnit;

class CartAdditionQuantityTest {
	@Test
	void 재료별_기준으로_큰술과작은술을_g으로_저장한다() {
		assertQuantity("1", RecipeUnit.TBSP, IngredientUnit.G, "0.5", "7.5", RecipeUnit.G, true);
		assertQuantity("1", RecipeUnit.TSP, IngredientUnit.G, "0.8", "4", RecipeUnit.G, true);
		assertQuantity("0.5", RecipeUnit.TSP, IngredientUnit.G, "0.8", "2", RecipeUnit.G, true);
		assertQuantity("0.001", RecipeUnit.KG, IngredientUnit.G, "0.5", "1", RecipeUnit.G, false);
		assertQuantity("1", RecipeUnit.G, IngredientUnit.G, "0.5", "1", RecipeUnit.G, false);
	}

	@Test
	void 환산값없는_재료와_개수는_기존단위를_유지하고_참기름은_ml이다() {
		assertQuantity("1", RecipeUnit.TBSP, IngredientUnit.ML, null, "15", RecipeUnit.ML, false);
		assertQuantity("1", RecipeUnit.TBSP, IngredientUnit.G, null, "15", RecipeUnit.ML, false);
		assertQuantity("1", RecipeUnit.TSP, null, null, "5", RecipeUnit.ML, false);
		assertQuantity("1", RecipeUnit.PACK, IngredientUnit.G, "0.5", "1", RecipeUnit.PACK, false);
		assertQuantity("0.5", RecipeUnit.KG, IngredientUnit.G, null, "0.5", RecipeUnit.KG, false);
	}

	@Test
	void 소수셋째자리로_반올림하되_0과_범위초과는_등록하지않는다() {
		assertQuantity("0.001", RecipeUnit.TBSP, IngredientUnit.G, "0.5", "0.008", RecipeUnit.G, true);
		assertThatThrownBy(() -> CartAdditionQuantity.from(new BigDecimal("0.001"), RecipeUnit.ML,
				IngredientUnit.G, new BigDecimal("0.1"))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> CartAdditionQuantity.from(new BigDecimal("9999999"), RecipeUnit.TBSP,
				IngredientUnit.G, new BigDecimal("0.5"))).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 저장량은_다른환산값으로_다시계산되지않고_근사여부가_합산과차감에_남는다() {
		var old = CartAdditionQuantity.from(BigDecimal.ONE, RecipeUnit.TBSP, IngredientUnit.G, new BigDecimal("0.5"));
		var revised = CartAdditionQuantity.from(BigDecimal.ONE, RecipeUnit.TBSP, IngredientUnit.G, new BigDecimal("0.6"));
		var stored = new CartItem(1L, 1L, 1L, null, 1L, "고춧가루", old.amount(), old.unit(), old.approximate());
		assertThat(revised.amount()).isEqualByComparingTo("9");
		assertThat(stored.normalized().amount()).isEqualByComparingTo("7.5");
		assertThat(stored.subtract(new BigDecimal("0.5")).normalized().amount()).isEqualByComparingTo("7");
		assertThat(stored.subtract(new BigDecimal("0.5")).approximate()).isTrue();
		var exact = new CartItem(2L, 1L, 1L, null, 1L, "고춧가루", BigDecimal.ONE, RecipeUnit.G);
		var merged = CartItem.normalizeAll(List.of(exact, stored)).getFirst();
		assertThat(merged.amount()).isEqualByComparingTo("8.5");
		assertThat(merged.approximate()).isTrue();
	}

	private void assertQuantity(String amount, RecipeUnit from, IngredientUnit to, String density,
			String expected, RecipeUnit unit, boolean approximate) {
		var result = CartAdditionQuantity.from(new BigDecimal(amount), from, to,
				density == null ? null : new BigDecimal(density));
		assertThat(result.amount()).isEqualByComparingTo(expected);
		assertThat(result.unit()).isEqualTo(unit);
		assertThat(result.approximate()).isEqualTo(approximate);
	}
}
