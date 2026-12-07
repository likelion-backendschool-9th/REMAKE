package com.remake.recipe.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import com.remake.ingredient.domain.IngredientUnit;

class UnitConversionTest {

	private static BigDecimal convert(String amount, RecipeUnit from, IngredientUnit to) {
		return UnitConversion.convert(new BigDecimal(amount), from, to).orElse(null);
	}

	@Test
	void 무게끼리와_부피끼리만_바꾼다() {
		assertThat(convert("150", RecipeUnit.G, IngredientUnit.KG)).isEqualByComparingTo("0.15");
		assertThat(convert("1.5", RecipeUnit.KG, IngredientUnit.G)).isEqualByComparingTo("1500");
		assertThat(convert("2", RecipeUnit.TBSP, IngredientUnit.ML)).isEqualByComparingTo("30");
		assertThat(convert("1", RecipeUnit.TSP, IngredientUnit.ML)).isEqualByComparingTo("5");
		assertThat(convert("1", RecipeUnit.CUP, IngredientUnit.L)).isEqualByComparingTo("0.2");
		assertThat(convert("300", RecipeUnit.G, IngredientUnit.ML)).isNull();
		assertThat(convert("1", RecipeUnit.TBSP, IngredientUnit.G)).isNull();
	}

	@Test
	void 개수_단위는_같은_단위끼리만_같다() {
		assertThat(convert("2", RecipeUnit.EA, IngredientUnit.EA)).isEqualByComparingTo("2");
		assertThat(convert("1", RecipeUnit.EA, IngredientUnit.PACK)).isNull();
		assertThat(convert("300", RecipeUnit.G, IngredientUnit.PACK)).isNull();
		assertThat(convert("1", RecipeUnit.BUNCH, IngredientUnit.EA)).isNull();
	}

	@Test
	void 꼬집과_약간은_바꾸지_않고_결과는_소수_셋째_자리에서_반올림한다() {
		assertThat(convert("1", RecipeUnit.PINCH, IngredientUnit.G)).isNull();
		assertThat(convert("1", RecipeUnit.TO_TASTE, IngredientUnit.G)).isNull();
		assertThat(UnitConversion.convert(null, RecipeUnit.G, IngredientUnit.G)).isEmpty();
		// 1/3컵 = 66.6ml → 0.0666L → 0.067L
		assertThat(convert("0.333", RecipeUnit.CUP, IngredientUnit.L)).isEqualByComparingTo("0.067");
	}

	private static ConvertedAmount convert(String amount, RecipeUnit from, IngredientUnit to, String gramsPerMl) {
		return UnitConversion.convertWithGramsPerMl(new BigDecimal(amount), from, to,
				gramsPerMl == null ? null : new BigDecimal(gramsPerMl)).orElse(null);
	}

	private static void assertConverted(ConvertedAmount actual, String amount, boolean approximate) {
		assertThat(actual).isNotNull();
		assertThat(actual.amount()).isEqualByComparingTo(amount);
		assertThat(actual.approximate()).isEqualTo(approximate);
	}

	@Test
	void g_ml이_있으면_부피와_무게를_바꾸고_근사로_표시한다() {
		// 고춧가루 0.5: 2큰술 = 30ml = 15g, 1컵 = 200ml = 100g
		assertConverted(convert("2", RecipeUnit.TBSP, IngredientUnit.G, "0.5"), "15", true);
		assertThat(convert("1", RecipeUnit.CUP, IngredientUnit.KG, "0.5").amount()).isEqualByComparingTo("0.1");
		// 다진마늘 0.8: 1작은술 = 5ml = 4g. g → ml은 나눈다
		assertThat(convert("1", RecipeUnit.TSP, IngredientUnit.G, "0.8").amount()).isEqualByComparingTo("4");
		assertConverted(convert("12", RecipeUnit.G, IngredientUnit.ML, "0.8"), "15", true);
		assertThat(convert("1", RecipeUnit.KG, IngredientUnit.L, "0.8").amount()).isEqualByComparingTo("1.25");
	}

	@Test
	void 같은_종류끼리는_기존_convert와_같고_근사가_아니다() {
		assertConverted(convert("2", RecipeUnit.TBSP, IngredientUnit.ML, "0.5"), "30", false);
		assertConverted(convert("150", RecipeUnit.G, IngredientUnit.KG, null), "0.15", false);
		assertThat(convert("0.333", RecipeUnit.CUP, IngredientUnit.L, "0.5").amount()).isEqualByComparingTo("0.067");
	}

	@Test
	void g_ml이_없거나_바꿀_수_없는_단위면_비어_있다() {
		assertThat(convert("1", RecipeUnit.TBSP, IngredientUnit.G, null)).isNull();
		assertThat(convert("1", RecipeUnit.TBSP, IngredientUnit.G, "0")).isNull();
		assertThat(convert("1", RecipeUnit.TBSP, IngredientUnit.G, "-0.5")).isNull();
		assertThat(convert("1", RecipeUnit.EA, IngredientUnit.G, "0.5")).isNull();
		assertThat(convert("1", RecipeUnit.TBSP, IngredientUnit.EA, "0.5")).isNull();
		assertThat(convert("1", RecipeUnit.PINCH, IngredientUnit.G, "0.5")).isNull();
		assertThat(UnitConversion.convertWithGramsPerMl(null, RecipeUnit.TBSP, IngredientUnit.G, BigDecimal.ONE))
				.isEmpty();
	}

	@Test
	void 부피_무게_환산은_마지막에만_소수_셋째_자리에서_반올림한다() {
		// 1g ÷ 0.3 = 3.333…ml → 3.333, 2g ÷ 0.3 = 6.666…ml → 6.667
		assertThat(convert("1", RecipeUnit.G, IngredientUnit.ML, "0.3").amount()).isEqualByComparingTo("3.333");
		assertThat(convert("2", RecipeUnit.G, IngredientUnit.ML, "0.3").amount()).isEqualByComparingTo("6.667");
		// 1/3큰술(0.333) × 15ml × 0.5 = 2.4975g → 2.498(중간 반올림 없음)
		assertThat(convert("0.333", RecipeUnit.TBSP, IngredientUnit.G, "0.5").amount()).isEqualByComparingTo("2.498");
	}
}
