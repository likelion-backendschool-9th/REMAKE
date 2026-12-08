package com.remake.mealplan.application.port.out;

import java.util.List;

import com.remake.mealplan.domain.MealPlanDish;

/** 식단표 요리 목록(resources/mealplan/dishes.json, #707). 앱이 켜질 때 한 번 읽은 값을 돌려준다. */
public interface LoadMealPlanDishesPort {

	List<MealPlanDish> load();
}
