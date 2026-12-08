package com.remake.mealplan.application.port.out;

import java.util.List;
import java.util.Map;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.mealplan.domain.MealPlanDish;

/** 식단표 요리 목록(resources/mealplan/dishes.json, #707). 앱이 켜질 때 한 번 읽은 값을 돌려준다. */
public interface LoadMealPlanDishesPort {

	List<MealPlanDish> load();

	/** 요리 재료 중 재료 사전에 없는 이름의 카테고리(냉면·새싹채소·우렁이 등). MealPlanIngredientNames가 사전에 없을 때만 본다. */
	Map<String, IngredientCategoryCode> ingredientCategories();
}
