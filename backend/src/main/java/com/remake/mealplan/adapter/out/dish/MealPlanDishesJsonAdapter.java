package com.remake.mealplan.adapter.out.dish;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.stream.Collectors;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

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

	MealPlanDishesJsonAdapter(JsonMapper jsonMapper) {
		this.dishes = read(jsonMapper, RESOURCE);
		log.info("식단표 요리 목록을 읽음: {}개", dishes.size());
	}

	@Override
	public List<MealPlanDish> load() {
		return dishes;
	}

	static List<MealPlanDish> read(JsonMapper jsonMapper, String resource) {
		DishesJson json;
		try (InputStream in = new ClassPathResource(resource).getInputStream()) {
			json = jsonMapper.readValue(in, DishesJson.class);
		} catch (IOException | JacksonException e) {
			throw new IllegalStateException("식단표 요리 목록 파일을 읽을 수 없습니다: " + resource, e);
		}
		if (json.dishes() == null || json.dishes().isEmpty()) {
			throw new IllegalStateException("식단표 요리 목록 파일이 비어 있습니다: " + resource);
		}
		return json.dishes().stream()
				.map(d -> MealPlanDish.catalog(d.no(), d.name(), d.code(), d.minutes(),
						d.meals().stream().map(MealType::valueOf).collect(Collectors.toSet()), d.required(), d.side(),
						d.protein(), d.vegetables(), d.group()))
				.toList();
	}

	record DishesJson(String source, List<DishJson> dishes) {
	}

	record DishJson(String no, String name, String code, int minutes, List<String> meals, List<String> required,
			List<String> side, boolean protein, int vegetables, String group) {
	}
}
