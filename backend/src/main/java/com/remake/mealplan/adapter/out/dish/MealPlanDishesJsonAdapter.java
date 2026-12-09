package com.remake.mealplan.adapter.out.dish;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.mealplan.application.port.out.LoadMealPlanDishesPort;
import com.remake.mealplan.domain.MealPlanDish;
import com.remake.mealplan.domain.MealType;

import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * resources/mealplan/dishes.json(요리 목록, #707)을 앱이 켜질 때 한 번 읽어 둔다.
 * 파일이 없거나 비면 앱이 뜨지 않는다.
 */
@Slf4j
@Component
class MealPlanDishesJsonAdapter implements LoadMealPlanDishesPort {

	static final String RESOURCE = "mealplan/dishes.json";

	private final List<MealPlanDish> dishes;
	private final Map<String, IngredientCategoryCode> ingredientCategories;

	MealPlanDishesJsonAdapter(JsonMapper jsonMapper) {
		DishesJson json = readJson(jsonMapper, RESOURCE);
		this.dishes = dishes(json, RESOURCE);
		this.ingredientCategories = ingredientCategories(json);
		log.info("식단표 요리 목록을 읽음: {}개, 사전에 없는 재료 카테고리 {}개", dishes.size(), ingredientCategories.size());
	}

	@Override
	public List<MealPlanDish> load() {
		return dishes;
	}

	@Override
	public Map<String, IngredientCategoryCode> ingredientCategories() {
		return ingredientCategories;
	}

	static List<MealPlanDish> read(JsonMapper jsonMapper, String resource) {
		return dishes(readJson(jsonMapper, resource), resource);
	}

	static Map<String, IngredientCategoryCode> readIngredientCategories(JsonMapper jsonMapper, String resource) {
		return ingredientCategories(readJson(jsonMapper, resource));
	}

	/** 사전에 없는 재료 카테고리 표. 없으면 빈 표, 모르는 카테고리 코드면 앱이 뜨지 않는다. */
	private static Map<String, IngredientCategoryCode> ingredientCategories(DishesJson json) {
		Map<String, IngredientCategoryCode> categories = new LinkedHashMap<>();
		if (json.ingredientCategories() != null) {
			json.ingredientCategories().forEach((name, code) -> categories.put(name.strip(),
					IngredientCategoryCode.valueOf(code)));
		}
		return Map.copyOf(categories);
	}

	private static DishesJson readJson(JsonMapper jsonMapper, String resource) {
		DishesJson json;
		try (InputStream in = new ClassPathResource(resource).getInputStream()) {
			json = jsonMapper.readValue(in, DishesJson.class);
		} catch (IOException | JacksonException e) {
			throw new IllegalStateException("식단표 요리 목록 파일을 읽을 수 없습니다: " + resource, e);
		}
		return json;
	}

	private static List<MealPlanDish> dishes(DishesJson json, String resource) {
		if (json.dishes() == null || json.dishes().isEmpty()) {
			throw new IllegalStateException("식단표 요리 목록 파일이 비어 있습니다: " + resource);
		}
		return json.dishes().stream()
				.map(d -> MealPlanDish.catalog(d.no(), d.name(), d.code(), d.minutes(),
						d.meals().stream().map(MealType::valueOf).collect(Collectors.toSet()), d.required(), d.side(),
						d.protein(), d.vegetables(), d.group()))
				.toList();
	}

	record DishesJson(String source, Map<String, String> ingredientCategories, List<DishJson> dishes) {
	}

	record DishJson(String no, String name, String code, int minutes, List<String> meals, List<String> required,
			List<String> side, boolean protein, int vegetables, String group) {
	}
}
