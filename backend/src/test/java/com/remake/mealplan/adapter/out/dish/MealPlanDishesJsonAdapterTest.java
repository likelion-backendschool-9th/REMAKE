package com.remake.mealplan.adapter.out.dish;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.mealplan.domain.MealPlanCombinationRules;
import com.remake.mealplan.domain.MealPlanDish;
import com.remake.mealplan.domain.MealPlanIngredientNames;

import tools.jackson.databind.json.JsonMapper;

/** 실제 요리 목록(dishes.json)과 실제 재료 사전(mfds/combination-check.json)을 맞대 본다(#707). */
class MealPlanDishesJsonAdapterTest {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	/** 사전 파일에서 catalog·synonyms만 읽은 기준(이 테스트에 필요한 것만). */
	private record DictionaryJson(Map<String, String> catalog, Map<String, String> synonyms) {
	}

	private static MealPlanCombinationRules dictionary() throws IOException {
		DictionaryJson json;
		try (InputStream in = new ClassPathResource("mfds/combination-check.json").getInputStream()) {
			json = JSON.readValue(in, DictionaryJson.class);
		}
		Map<String, IngredientCategoryCode> catalog = new LinkedHashMap<>();
		json.catalog().forEach((name, code) -> catalog.put(name, IngredientCategoryCode.valueOf(code)));
		return new MealPlanCombinationRules(catalog, json.synonyms(), Map.of(), Map.of(), Set.of());
	}

	@Test
	void 요리_목록의_모든_재료는_사전이나_요리_목록의_카테고리_표로_카테고리가_정해진다() throws IOException {
		List<MealPlanDish> dishes = MealPlanDishesJsonAdapter.read(JSON, MealPlanDishesJsonAdapter.RESOURCE);
		Map<String, IngredientCategoryCode> table = MealPlanDishesJsonAdapter.readIngredientCategories(JSON,
				MealPlanDishesJsonAdapter.RESOURCE);
		MealPlanIngredientNames names = new MealPlanIngredientNames(dictionary(), table);

		List<String> unknown = dishes.stream()
				.flatMap(dish -> Stream.concat(dish.required().stream(), dish.side().stream()))
				.distinct()
				.filter(name -> names.categoryOf(name).isEmpty())
				.toList();

		// 사전에 없는 재료가 요리 목록에 새로 생기면 build_dishes.py의 INGREDIENT_CATEGORIES에 더한다
		assertThat(unknown).isEmpty();
		assertThat(table).hasSize(15).containsEntry("냉면", IngredientCategoryCode.GRAIN)
				.containsEntry("우렁이", IngredientCategoryCode.SEAFOOD);
	}

	@Test
	void 요리의_단백질_포함은_필수_재료에_단백질_재료가_있는지와_같다() throws IOException {
		List<MealPlanDish> dishes = MealPlanDishesJsonAdapter.read(JSON, MealPlanDishesJsonAdapter.RESOURCE);
		MealPlanIngredientNames names = new MealPlanIngredientNames(dictionary(),
				MealPlanDishesJsonAdapter.readIngredientCategories(JSON, MealPlanDishesJsonAdapter.RESOURCE));

		// 곁재료의 단백질은 세지 않는다. 알레르기로 빠지면 고단백 후보에 단백질 없는 요리가 남기 때문이다(#707 B1)
		List<String> mismatched = dishes.stream()
				.filter(dish -> dish.protein() != dish.required().stream().anyMatch(names::isProtein))
				.map(MealPlanDish::name)
				.toList();

		assertThat(mismatched).isEmpty();
		assertThat(dishes.stream().filter(MealPlanDish::protein)).hasSize(149);
	}

	@Test
	void 카테고리_표의_이름은_사전에_없는_것만_둔다() throws IOException {
		MealPlanIngredientNames dictionaryOnly = new MealPlanIngredientNames(dictionary());
		Map<String, IngredientCategoryCode> table = MealPlanDishesJsonAdapter.readIngredientCategories(JSON,
				MealPlanDishesJsonAdapter.RESOURCE);

		assertThat(table.keySet()).allSatisfy(name -> assertThat(dictionaryOnly.categoryOf(name)).isEmpty());
	}
}
