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
import com.remake.mealplan.application.port.out.LoadMealPlanDishesPort;
import com.remake.mealplan.domain.FridgeStock;
import com.remake.mealplan.domain.MealPlanCombinationRules;
import com.remake.mealplan.domain.MealPlanDish;
import com.remake.mealplan.domain.MealType;
import com.remake.share.application.port.in.GetReferenceSharedRecipesUseCase;
import com.remake.share.application.port.in.ReferenceSharedRecipe;

class MealPlanDishCandidatesTest {

	private static final List<FridgeStock> FRIDGE = List.of(
			new FridgeStock(1L, "감자", new BigDecimal("3"), IngredientUnit.EA, LocalDate.of(2026, 12, 10)));
	private static final MealPlanDish CATALOG_DISH = MealPlanDish.catalog("E20-1", "두부조림", "M03", 20,
			Set.of(MealType.DINNER), List.of("두부"), List.of("대파"), false, 1, "E20");

	private final GetReferenceSharedRecipesUseCase useCase = mock(GetReferenceSharedRecipesUseCase.class);
	private final LoadMealPlanDishesPort dishesPort = new LoadMealPlanDishesPort() {

		@Override
		public List<MealPlanDish> load() {
			return List.of(CATALOG_DISH);
		}

		@Override
		public Map<String, IngredientCategoryCode> ingredientCategories() {
			return Map.of();
		}
	};
	private final LoadMealPlanCombinationRulesPort rulesPort = MealPlanDishCandidatesTest::rules;

	private static MealPlanCombinationRules rules() {
		Map<String, IngredientCategoryCode> catalog = new LinkedHashMap<>();
		catalog.put("감자", IngredientCategoryCode.VEGETABLE);
		catalog.put("양파", IngredientCategoryCode.VEGETABLE);
		catalog.put("두부", IngredientCategoryCode.BEAN_TOFU);
		catalog.put("간장", IngredientCategoryCode.SEASONING);
		return new MealPlanCombinationRules(catalog, Map.of(), Map.of(), Map.of(), Set.of(), Set.of(), List.of(),
				Set.of(), Set.of(), Set.of(), Map.of());
	}

	private MealPlanDishCandidates candidates(boolean sharedEnabled) {
		return new MealPlanDishCandidates(dishesPort, useCase, rulesPort, sharedEnabled);
	}

	@Test
	void 요리_목록_뒤에_냉장고와_겹치는_공유_후보를_제목_하나당_하나씩_붙인다() {
		given(useCase.getReferenceRecipes(MealPlanDishCandidates.SHARED_CANDIDATES)).willReturn(List.of(
				new ReferenceSharedRecipe(10L, "감자조림", List.of("감자", "간장"), 20, 5),
				// 냉장고와 겹치는 재료가 없다
				new ReferenceSharedRecipe(11L, "양파볶음", List.of("양파"), 10, 4),
				// 같은 제목은 먼저 온 것(저장 수가 많은 것)만
				new ReferenceSharedRecipe(12L, "감자조림", List.of("감자", "양파"), 25, 3),
				// 사전에 없는 재료뿐이라 후보가 아니다
				new ReferenceSharedRecipe(13L, "콜라", List.of("콜라"), 5, 2),
				// 제목에 사용자가 입력한 재료 이름이 있다
				new ReferenceSharedRecipe(14L, "햇감자볶음", List.of("햇감자"), 10, 1)));

		List<MealPlanDish> found = candidates(true).load(FRIDGE);

		assertThat(found).extracting(MealPlanDish::key).containsExactly("E20-1", "S-10");
		MealPlanDish shared = found.get(1);
		assertThat(shared.source()).isEqualTo(MealPlanDish.Source.SHARED);
		assertThat(shared.saveCount()).isEqualTo(5);
		assertThat(shared.minutes()).isEqualTo(20);
		assertThat(shared.required()).containsExactly("감자");
	}

	@Test
	void 설정을_끄면_공유_기능을_부르지_않고_요리_목록만이다() {
		assertThat(candidates(false).load(FRIDGE)).containsExactly(CATALOG_DISH);
		verifyNoInteractions(useCase);
	}

	@Test
	void 공유_레시피를_읽다_실패하면_요리_목록만으로_이어간다() {
		given(useCase.getReferenceRecipes(anyInt())).willThrow(new IllegalStateException("DB 오류"));

		assertThat(candidates(true).load(FRIDGE)).containsExactly(CATALOG_DISH);
	}

	@Test
	void 냉장고가_비면_공유_후보를_읽지_않는다() {
		assertThat(candidates(true).load(List.of())).containsExactly(CATALOG_DISH);
		verifyNoInteractions(useCase);
	}
}
