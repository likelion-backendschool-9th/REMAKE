package com.remake.mealplan.adapter.out.dish;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.remake.mealplan.domain.MealPlanDish;
import com.remake.mealplan.domain.SharedDishEstimator;

import tools.jackson.databind.json.JsonMapper;

/** 공유 레시피 유형 코드 끝말 표를 실제 요리 목록(dishes.json) 이름에 대 본다(#707). */
class SharedDishEstimatorCatalogTest {

	@Test
	void 요리_목록_이름의_끝말로_정한_코드가_목록의_코드와_5개_빼고_같다() {
		List<MealPlanDish> dishes = MealPlanDishesJsonAdapter.read(JsonMapper.builder().build(),
				MealPlanDishesJsonAdapter.RESOURCE);

		List<String> different = dishes.stream()
				.filter(dish -> !SharedDishEstimator.codeOf(dish.name()).equals(dish.code()))
				.map(MealPlanDish::name)
				.toList();

		// 끝말이 다른 유형의 이름인 요리(그래놀라·요거트볼·잡채·불고기)와 표에 없는 이름(미네스트로네)
		assertThat(dishes).hasSize(264);
		assertThat(different).containsExactlyInAnyOrder("요거트그래놀라", "시리얼요거트볼", "고추잡채", "콩나물불고기",
				"미네스트로네");
	}
}
