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
 * <li>가벼운 식단(DIET): 밥 1인분 쌀 {@link #DIET_RICE_CUP_PER_SERVING}컵. 지시문 기본값(0.5컵 안팎)보다 많은 쌀 줄은 이 양으로 줄인다.
 * 지시문 6번이 조리 단계에 고기·채소·쌀은 양 없이 이름만 쓰게 해서 단계와 어긋나지 않는다. 기름은 단계에 양("식용유 1큰술")이
 * 들어가 서버가 줄이지 않는다(지시만).</li>
 * </ul>
 * 숫자는 기획 문서에 목적별 기준이 없어 정한 제안이다(칼로리·의료 목표는 두지 않는다는 규칙에 맞춰 재료 양으로만 둔다).
 */
public final class MealPlanPurposeAmounts {

	/** 가벼운 식단의 밥 1인분 쌀(컵). */
	public static final BigDecimal DIET_RICE_CUP_PER_SERVING = new BigDecimal("0.3");

	/** 밥 짓는 곡물 이름(지시문은 "쌀"로 쓰게 하고, 계량 환산표 V51과 같은 곡물). */
	private static final Set<String> RICE_NAMES = Set.of("쌀", "현미", "찹쌀", "흑미", "잡곡");

	private MealPlanPurposeAmounts() {
	}

	/** 목적별 상한을 넘는 줄을 상한으로 줄인다. 지금은 가벼운 식단의 쌀만. 다른 목적·재료는 그대로. */
	public static List<SlotIngredient> limit(MealPurpose purpose, int servings, List<SlotIngredient> ingredients) {
		if (purpose != MealPurpose.DIET) {
			return ingredients;
		}
		BigDecimal maxCups = DIET_RICE_CUP_PER_SERVING.multiply(BigDecimal.valueOf(servings));
		BigDecimal maxMl = maxCups.multiply(UnitConversion.CUP_ML);
		return ingredients.stream()
				.map(ingredient -> volumeMl(ingredient)
						.filter(ml -> RICE_NAMES.contains(ingredient.name().strip()) && ml.compareTo(maxMl) > 0)
						.map(ml -> new SlotIngredient(ingredient.fridgeIngredientId(), ingredient.name(), maxCups,
								RecipeUnit.CUP, ingredient.categoryCode()))
						.orElse(ingredient))
				.toList();
	}

	/** 부피 단위(ml·L·큰술·작은술·컵)로 쓴 줄의 양(ml). 무게·개수·꼬집은 비어 있다. */
	private static Optional<BigDecimal> volumeMl(SlotIngredient ingredient) {
		if (!ingredient.isMeasured()) {
			return Optional.empty();
		}
		return UnitConversion.dimensionOf(ingredient.unit())
				.filter(dimension -> dimension == Dimension.VOLUME)
				.map(dimension -> ingredient.amount().multiply(UnitConversion.factorOf(ingredient.unit())));
	}
}
