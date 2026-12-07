package com.remake.mealplan.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.remake.recipe.domain.RecipeUnit;
import com.remake.recipe.domain.UnitConversion;
import com.remake.recipe.domain.UnitConversion.Dimension;

/**
 * 목적별 재료 양(12-07 식단표 정밀 분석 D7, 식단표 담당 제안). 목적 지시문만으로는 결과가 달라지지 않아(원문 600여 칸에서 목적마다
 * 조리 시간·재료 수·기름·쌀 양이 거의 같음) 서버가 확인할 수 있는 숫자로 둔다.
 * <ul>
 * <li>가벼운 식단(DIET): 밥 1인분 쌀 {@link #DIET_RICE_G_PER_SERVING}g(약 0.3컵). 지시문 기본값(1인분 80g, 밥 한 공기)보다 많은
 * 쌀 줄은 이 양(g)으로 줄인다. 지시문은 쌀을 g으로 쓰게 하지만 컵 등 부피로 쓴 줄도 1인분 {@link #DIET_RICE_CUP_PER_SERVING}컵이
 * 넘으면 같은 g으로 바꿔 줄인다. 지시문 6번이 조리 단계에 고기·채소·쌀은 양 없이 이름만 쓰게 해서 단계와 어긋나지 않는다.
 * 기름은 단계에 양("식용유 1큰술")이 들어가 서버가 줄이지 않는다(지시만).</li>
 * </ul>
 * 숫자는 기획 문서에 목적별 기준이 없어 정한 제안이다(칼로리·의료 목표는 두지 않는다는 규칙에 맞춰 재료 양으로만 둔다).
 */
public final class MealPlanPurposeAmounts {

	/** 가벼운 식단의 밥 1인분 쌀(g). 쌀 0.3컵(60ml × 0.8g/ml ≈ 48g)을 반올림한 값. */
	public static final BigDecimal DIET_RICE_G_PER_SERVING = BigDecimal.valueOf(50);
	/** 부피로 쓴 쌀 줄이 이 양(1인분 컵)을 넘으면 줄인다. */
	static final BigDecimal DIET_RICE_CUP_PER_SERVING = new BigDecimal("0.3");

	/** 밥 짓는 곡물 이름(지시문은 "쌀"로 쓰게 하고, 계량 환산표 V51과 같은 곡물). */
	private static final Set<String> RICE_NAMES = Set.of("쌀", "현미", "찹쌀", "흑미", "잡곡");

	private MealPlanPurposeAmounts() {
	}

	/** 목적별 상한을 넘는 줄을 상한(g)으로 줄인다. 지금은 가벼운 식단의 쌀만. 다른 목적·재료는 그대로. */
	public static List<SlotIngredient> limit(MealPurpose purpose, int servings, List<SlotIngredient> ingredients) {
		if (purpose != MealPurpose.DIET) {
			return ingredients;
		}
		BigDecimal n = BigDecimal.valueOf(servings);
		BigDecimal maxGrams = DIET_RICE_G_PER_SERVING.multiply(n);
		BigDecimal maxMl = DIET_RICE_CUP_PER_SERVING.multiply(n).multiply(UnitConversion.CUP_ML);
		return ingredients.stream()
				.map(ingredient -> RICE_NAMES.contains(ingredient.name().strip()) && over(ingredient, maxGrams, maxMl)
						? new SlotIngredient(ingredient.fridgeIngredientId(), ingredient.name(), maxGrams, RecipeUnit.G,
								ingredient.categoryCode())
						: ingredient)
				.toList();
	}

	/** 무게(g·kg)면 maxGrams, 부피(ml·L·큰술·작은술·컵)면 maxMl을 넘는지. 개수·꼬집·약간은 줄이지 않는다. */
	private static boolean over(SlotIngredient ingredient, BigDecimal maxGrams, BigDecimal maxMl) {
		if (!ingredient.isMeasured()) {
			return false;
		}
		Optional<Dimension> dimension = UnitConversion.dimensionOf(ingredient.unit());
		BigDecimal base = ingredient.amount().multiply(UnitConversion.factorOf(ingredient.unit()));
		return dimension.map(d -> d == Dimension.WEIGHT ? base.compareTo(maxGrams) > 0
				: d == Dimension.VOLUME && base.compareTo(maxMl) > 0).orElse(false);
	}
}
