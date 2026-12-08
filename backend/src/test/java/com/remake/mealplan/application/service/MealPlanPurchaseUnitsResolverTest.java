package com.remake.mealplan.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.remake.ingredient.application.port.in.ResolveIngredientUnitUseCase;
import com.remake.ingredient.application.port.in.ResolveIngredientUnitUseCase.UnitLookup;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.ResolvedIngredientUnit;
import com.remake.mealplan.application.port.out.LoadMealPlanCombinationRulesPort;
import com.remake.mealplan.domain.MealPlanCombinationRules;
import com.remake.mealplan.domain.MealPlanPurchaseUnits;

class MealPlanPurchaseUnitsResolverTest {

	private final ResolveIngredientUnitUseCase useCase = mock(ResolveIngredientUnitUseCase.class);
	private final LoadMealPlanCombinationRulesPort rulesPort = MealPlanPurchaseUnitsResolverTest::rules;
	private final MealPlanPurchaseUnitsResolver resolver = new MealPlanPurchaseUnitsResolver(useCase, rulesPort);

	private static MealPlanCombinationRules rules() {
		Map<String, IngredientCategoryCode> catalog = new LinkedHashMap<>();
		catalog.put("대파", IngredientCategoryCode.VEGETABLE);
		catalog.put("돼지고기", IngredientCategoryCode.MEAT);
		return new MealPlanCombinationRules(catalog, Map.of(), Map.of(), Map.of(), Set.of(), Set.of(), List.of(),
				Set.of(), Set.of(), Set.of(), Map.of());
	}

	@Test
	void 이름_목록의_단위를_식단표_사전_카테고리로_한_번에_정한다() {
		List<UnitLookup> expected = List.of(new UnitLookup("대파", IngredientCategoryCode.VEGETABLE),
				new UnitLookup("돼지고기", IngredientCategoryCode.MEAT), new UnitLookup("고수", null));
		given(useCase.resolveUnits(expected)).willReturn(List.of(
				ResolvedIngredientUnit.fromCatalog(IngredientUnit.BUNCH),
				ResolvedIngredientUnit.fromCatalog(IngredientUnit.G), ResolvedIngredientUnit.defaultUnit()));

		// 빈 이름은 건너뛰고, 앞뒤 공백을 지운 같은 이름은 한 번만 묻는다
		MealPlanPurchaseUnits units = resolver.resolve(Arrays.asList("대파", " 돼지고기 ", "대파", " ", null, "고수"));

		assertThat(units.unitOf("대파", IngredientCategoryCode.VEGETABLE)).isEqualTo(IngredientUnit.BUNCH);
		assertThat(units.unitOf("돼지고기", IngredientCategoryCode.MEAT)).isEqualTo(IngredientUnit.G);
		assertThat(units.unitOf("고수", null)).isEqualTo(IngredientUnit.EA);
		verify(useCase, times(1)).resolveUnits(expected);
		verify(useCase, never()).resolveUnit(any(), any());
	}

	@Test
	void 미리_정하지_않은_이름은_그_하나만_다시_묻는다() {
		given(useCase.resolveUnit("두부", IngredientCategoryCode.BEAN_TOFU)).willReturn(IngredientUnit.PACK);

		MealPlanPurchaseUnits units = resolver.resolve(List.of());

		assertThat(units.unitOf("두부", IngredientCategoryCode.BEAN_TOFU)).isEqualTo(IngredientUnit.PACK);
		verify(useCase, never()).resolveUnits(any());
	}

	@Test
	void 이름이_없으면_재료_영역을_부르지_않는다() {
		resolver.resolve(List.of(" "));

		verifyNoInteractions(useCase);
	}
}
