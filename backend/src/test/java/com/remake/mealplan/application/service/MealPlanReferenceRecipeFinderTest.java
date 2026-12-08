package com.remake.mealplan.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.mealplan.application.port.out.LoadMealPlanCombinationRulesPort;
import com.remake.mealplan.domain.AllergenIngredients;
import com.remake.mealplan.domain.FridgeStock;
import com.remake.mealplan.domain.MealPlanCombinationRules;
import com.remake.mealplan.domain.ReferenceRecipe;
import com.remake.share.application.port.in.GetReferenceSharedRecipesUseCase;
import com.remake.share.application.port.in.ReferenceSharedRecipe;

class MealPlanReferenceRecipeFinderTest {

	private static final List<FridgeStock> FRIDGE = List.of(
			new FridgeStock(1L, "감자", new BigDecimal("3"), IngredientUnit.EA, LocalDate.of(2026, 12, 10)));
	private static final AllergenIngredients NONE = AllergenIngredients.of(List.of());

	private final GetReferenceSharedRecipesUseCase useCase = mock(GetReferenceSharedRecipesUseCase.class);
	private final LoadMealPlanCombinationRulesPort rulesPort = () -> rules();

	private static MealPlanCombinationRules rules() {
		Map<String, IngredientCategoryCode> catalog = new LinkedHashMap<>();
		catalog.put("감자", IngredientCategoryCode.VEGETABLE);
		return new MealPlanCombinationRules(catalog, Map.of(), Map.of(), Map.of(), Set.of(), Set.of(), List.of(),
				Set.of(), Set.of(), Set.of(), Map.of());
	}

	@Test
	void 공유_레시피_후보를_읽어_겹치는_레시피를_원본_제목과_재료_사전_이름으로_고른다() {
		given(useCase.getReferenceRecipes(MealPlanReferenceRecipeFinder.CANDIDATES)).willReturn(List.of(
				new ReferenceSharedRecipe(10L, "감자조림", List.of("햇감자(직접 입력)", "간장"), 20, 3),
				new ReferenceSharedRecipe(11L, "콜라", List.of("콜라"), 5, 1)));

		List<ReferenceRecipe> found = new MealPlanReferenceRecipeFinder(useCase, rulesPort, true).find(FRIDGE, NONE, 1L);

		assertThat(found).containsExactly(new ReferenceRecipe("감자조림", List.of("감자")));
	}

	@Test
	void 설정을_끄면_공유_기능을_부르지_않고_빈_목록이다() {
		assertThat(new MealPlanReferenceRecipeFinder(useCase, rulesPort, false).find(FRIDGE, NONE, 1L)).isEmpty();
		verifyNoInteractions(useCase);
	}

	@Test
	void 공유_레시피를_읽다_실패하면_빈_목록으로_생성을_이어간다() {
		given(useCase.getReferenceRecipes(anyInt())).willThrow(new IllegalStateException("DB 오류"));

		assertThat(new MealPlanReferenceRecipeFinder(useCase, rulesPort, true).find(FRIDGE, NONE, 1L)).isEmpty();
	}
}
