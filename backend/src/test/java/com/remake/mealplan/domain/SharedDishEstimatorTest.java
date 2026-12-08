package com.remake.mealplan.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.remake.ingredient.domain.IngredientCategoryCode;

class SharedDishEstimatorTest {

	private final SharedDishEstimator estimator = new SharedDishEstimator(rules());

	private static MealPlanCombinationRules rules() {
		Map<String, IngredientCategoryCode> catalog = new LinkedHashMap<>();
		catalog.put("돼지고기", IngredientCategoryCode.MEAT);
		catalog.put("삼겹살", IngredientCategoryCode.MEAT);
		catalog.put("쇠고기", IngredientCategoryCode.MEAT);
		catalog.put("소고기", IngredientCategoryCode.MEAT);
		catalog.put("김치", IngredientCategoryCode.SIDE_DISH);
		catalog.put("두부", IngredientCategoryCode.BEAN_TOFU);
		catalog.put("대파", IngredientCategoryCode.VEGETABLE);
		catalog.put("양파", IngredientCategoryCode.VEGETABLE);
		catalog.put("감자", IngredientCategoryCode.VEGETABLE);
		catalog.put("무", IngredientCategoryCode.VEGETABLE);
		catalog.put("콩나물", IngredientCategoryCode.VEGETABLE);
		catalog.put("쌀", IngredientCategoryCode.GRAIN);
		catalog.put("계란", IngredientCategoryCode.DAIRY_EGG);
		catalog.put("달걀", IngredientCategoryCode.DAIRY_EGG);
		catalog.put("참치캔", IngredientCategoryCode.SEAFOOD);
		catalog.put("간장", IngredientCategoryCode.SEASONING);
		catalog.put("소금", IngredientCategoryCode.SEASONING);
		catalog.put("참기름", IngredientCategoryCode.SEASONING);
		catalog.put("마요네즈", IngredientCategoryCode.SEASONING);
		catalog.put("물", IngredientCategoryCode.BEVERAGE);
		return new MealPlanCombinationRules(catalog, Map.of("계란", "달걀", "소고기", "쇠고기"), Map.of(),
				Map.of("삼겹살", "돼지고기", "돼지고기", "돼지고기", "쌀", "쌀"), Set.of("물"), Set.of(), List.of(),
				Set.of(), Set.of(), Set.of(), Map.of());
	}

	private Optional<MealPlanDish> estimate(String title, int minutes, String... ingredients) {
		return estimator.estimate(7L, title, List.of(ingredients), minutes, 3);
	}

	@Test
	void 공유_레시피를_요리_후보로_바꾼다() {
		MealPlanDish dish = estimate("돼지고기 김치찌개", 25, "돼지고기", "김치", "두부", "대파", "양파", "간장", "물").orElseThrow();

		assertThat(dish.key()).isEqualTo("S-7");
		assertThat(dish.name()).isEqualTo("돼지고기 김치찌개");
		assertThat(dish.source()).isEqualTo(MealPlanDish.Source.SHARED);
		assertThat(dish.saveCount()).isEqualTo(3);
		assertThat(dish.code()).isEqualTo("S01");
		assertThat(dish.minutes()).isEqualTo(25);
		assertThat(dish.group()).isNull();
		// 필수 = 제목에 든 재료 + 단백질 재료, 곁재료 = 나머지(기본 양념·물 뺌)
		assertThat(dish.required()).containsExactly("돼지고기", "김치");
		assertThat(dish.side()).containsExactly("두부", "대파", "양파");
		assertThat(dish.protein()).isTrue();
		assertThat(dish.vegetables()).isEqualTo(2);
		assertThat(dish.meals()).containsExactlyInAnyOrder(MealType.LUNCH, MealType.DINNER);
	}

	@Test
	void 제목에_사용자가_입력한_재료_이름이_들어_있으면_후보가_아니다() {
		assertThat(estimate("엄마표 김치찌개", 25, "엄마표 김치", "돼지고기")).isEmpty();
		// 제목에 안 들어간 원문 재료는 사전 이름으로 바꿔 쓴다
		MealPlanDish dish = estimate("돼지고기찌개", 25, "엄마표 김치", "돼지고기").orElseThrow();
		assertThat(dish.required()).containsExactly("돼지고기");
		assertThat(dish.side()).containsExactly("김치");
	}

	@Test
	void 재료는_사전_이름으로_바꾸고_사전에_없는_재료와_기본_양념은_버린다() {
		MealPlanDish dish = estimate("감자조림", 20, "감자(큰 것)", "콜라", "진간장", "참기름 약간", "마요네즈", "다진 대파")
				.orElseThrow();

		// 기본이 아닌 양념(마요네즈)은 남는다. "다진 대파"는 이름에 든 사전 이름(대파)
		assertThat(dish.required()).containsExactly("감자");
		assertThat(dish.side()).containsExactly("마요네즈", "대파");
	}

	@Test
	void 쌀이_있으면_필수_재료_맨_앞에_쌀을_넣고_곁재료에서_뺀다() {
		MealPlanDish dish = estimate("김치볶음밥", 15, "김치", "밥", "계란", "대파").orElseThrow();

		assertThat(dish.code()).isEqualTo("R03");
		// 계란은 단백질 재료라 필수
		assertThat(dish.required()).containsExactly("쌀", "김치", "계란");
		assertThat(dish.side()).containsExactly("대파");
		// 볶음밥은 아침 유형, 15분 이하
		assertThat(dish.meals()).isEqualTo(EnumSet.allOf(MealType.class));
	}

	@Test
	void 제목_재료와_단백질_재료가_없으면_첫_재료가_필수다() {
		MealPlanDish dish = estimate("채소볶음", 10, "양파", "감자").orElseThrow();

		assertThat(dish.required()).containsExactly("양파");
		assertThat(dish.side()).containsExactly("감자");
		assertThat(dish.protein()).isFalse();
	}

	@Test
	void 한_글자_재료는_제목_재료로_보지_않는다() {
		// "무"가 "무침"에 걸리지 않는다
		MealPlanDish dish = estimate("콩나물무침", 10, "무", "콩나물").orElseThrow();

		assertThat(dish.required()).containsExactly("콩나물");
		assertThat(dish.side()).containsExactly("무");
	}

	@Test
	void 재료를_적은_표기가_제목에_있으면_사전_기준_이름이_달라도_제목_재료다() {
		MealPlanDish dish = estimate("소고기 무국", 30, "무", "소고기", "대파").orElseThrow();

		assertThat(dish.required()).containsExactly("쇠고기");
		assertThat(dish.code()).isEqualTo("S02");
	}

	@Test
	void 아침_유형이라도_15분을_넘으면_점심_저녁만이다() {
		assertThat(estimate("참치죽", 20, "쌀", "참치캔").orElseThrow().meals())
				.containsExactlyInAnyOrder(MealType.LUNCH, MealType.DINNER);
		assertThat(estimate("참치마요덮밥", 10, "밥", "참치캔", "마요네즈").orElseThrow().meals())
				.isEqualTo(EnumSet.allOf(MealType.class));
		// 아침 유형이 아니면 짧아도 점심·저녁만
		assertThat(estimate("두부구이", 10, "두부").orElseThrow().meals())
				.containsExactlyInAnyOrder(MealType.LUNCH, MealType.DINNER);
	}

	@Test
	void 후보가_될_수_없는_레시피는_비어_있다() {
		assertThat(estimate(" ", 10, "감자")).isEmpty();
		assertThat(estimate("감자볶음", 0, "감자")).isEmpty();
		assertThat(estimate("물", 5, "물", "소금", "콜라")).isEmpty();
	}

	@Test
	void 유형_코드는_긴_끝말부터_맞추고_표에_없으면_기타다() {
		assertThat(SharedDishEstimator.codeOf("새우 볶음밥")).isEqualTo("R03");
		assertThat(SharedDishEstimator.codeOf("버섯볶음")).isEqualTo("M01");
		assertThat(SharedDishEstimator.codeOf("콩나물밥")).isEqualTo("R09");
		assertThat(SharedDishEstimator.codeOf("오므라이스")).isEqualTo("R08");
		assertThat(SharedDishEstimator.codeOf("하이라이스")).isEqualTo("R07");
		assertThat(SharedDishEstimator.codeOf("닭볶음탕")).isEqualTo("S03");
		assertThat(SharedDishEstimator.codeOf("탕수육")).isEqualTo("M07");
		assertThat(SharedDishEstimator.codeOf("감자전(바삭)")).isEqualTo("M06");
		assertThat(SharedDishEstimator.codeOf("감바스")).isEqualTo(SharedDishEstimator.OTHER_CODE);
	}
}
