package com.remake.mealplan.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.remake.ingredient.domain.IngredientCategoryCode;

class MealPlanCombinationRulesTest {

	/** 작은 사전: 대파·쪽파는 "파" 무리, 식빵은 "빵" 무리, 콜라비는 사전과 연결하지 않는다. */
	private static MealPlanCombinationRules rules() {
		Map<String, IngredientCategoryCode> catalog = new LinkedHashMap<>();
		catalog.put("대파", IngredientCategoryCode.VEGETABLE);
		catalog.put("쪽파", IngredientCategoryCode.VEGETABLE);
		catalog.put("두부", IngredientCategoryCode.BEAN_TOFU);
		catalog.put("딸기", IngredientCategoryCode.FRUIT);
		catalog.put("우유", IngredientCategoryCode.DAIRY_EGG);
		catalog.put("식빵", IngredientCategoryCode.GRAIN);
		catalog.put("쌀", IngredientCategoryCode.GRAIN);
		catalog.put("간장", IngredientCategoryCode.SEASONING);
		catalog.put("계란", IngredientCategoryCode.DAIRY_EGG);
		catalog.put("달걀", IngredientCategoryCode.DAIRY_EGG);
		catalog.put("콜라", IngredientCategoryCode.BEVERAGE);
		catalog.put("생수", IngredientCategoryCode.BEVERAGE);
		catalog.put("바나나", IngredientCategoryCode.FRUIT);
		catalog.put("버터", IngredientCategoryCode.DAIRY_EGG);
		catalog.put("감자", IngredientCategoryCode.VEGETABLE);
		catalog.put("자두", IngredientCategoryCode.FRUIT);
		catalog.put("두부조림", IngredientCategoryCode.SIDE_DISH);
		return new MealPlanCombinationRules(catalog, Map.of("계란", "달걀"),
				Map.of("콜라비", new MealPlanCombinationRules.Alias(null, IngredientCategoryCode.VEGETABLE),
						"간장소스", new MealPlanCombinationRules.Alias("간장", null)),
				Map.of("대파", "파", "쪽파", "파", "식빵", "빵"), Set.of("생수"));
	}

	@Test
	void 이름_안에_사전_이름이_들어_있으면_가장_긴_것으로_맞춘다() {
		assertThat(rules().keyOf("다진 대파")).hasValue("파");
		assertThat(rules().keyOf("딸기(냉동)")).hasValue("딸기");
		assertThat(rules().keyOf("유기농 두부")).hasValue("두부");
		// 길이가 같으면 이름에서 더 뒤에 있는 것(한국어 합성어는 뒤가 중심)
		assertThat(rules().keyOf("두부딸기")).hasValue("딸기");
		assertThat(rules().keyOf("딸기두부")).hasValue("두부");
		// 한 글자 사전 이름(쌀)은 똑같을 때만 맞춘다
		assertThat(rules().keyOf("국산 쌀")).isEmpty();
	}

	@Test
	void 사전_이름이나_별칭과_정확히_같은_이름만_사전_이름으로_본다() {
		// 무리로 묶이는 이름, 양념, 별칭, 같은 재료 다른 표기, 띄어쓰기·괄호만 다른 이름
		assertThat(rules().isDictionaryName("대파")).isTrue();
		assertThat(rules().isDictionaryName("간장")).isTrue();
		assertThat(rules().isDictionaryName("간장 소스")).isTrue();
		assertThat(rules().isDictionaryName("계란")).isTrue();
		assertThat(rules().isDictionaryName("딸기(냉동)")).isTrue();
		// keyOf가 쌀로 보는 짧은 밥
		assertThat(rules().isDictionaryName("현미밥")).isTrue();
		// 사전 이름을 품고 있을 뿐인 이름(keyOf는 맞추지만 원문)과 못 맞추는 이름
		assertThat(rules().isDictionaryName("유기농 두부")).isFalse();
		assertThat(rules().isDictionaryName("우리집 비법소스")).isFalse();
		assertThat(rules().isDictionaryName("볶음밥")).isFalse();
		assertThat(rules().isDictionaryName(" ")).isFalse();
	}

	@Test
	void 네_글자_이하_밥은_쌀로_보고_볶음밥은_그대로_둔다() {
		assertThat(rules().keyOf("밥")).hasValue("쌀");
		assertThat(rules().keyOf("현미밥")).hasValue("쌀");
		assertThat(rules().keyOf("볶음밥")).isEmpty();
	}

	@Test
	void 사전과_못_맞춘_이름_양념_물_고침표에서_뺀_이름은_검사하지_않는다() {
		assertThat(rules().keyOf("고수")).isEmpty();
		assertThat(rules().keyOf("간장")).isEmpty();
		assertThat(rules().keyOf("간장 소스")).isEmpty();
		assertThat(rules().keyOf("생수")).isEmpty();
		// 콜라비는 "콜라"가 들어 있지만 고침표에서 사전과 연결하지 않았다
		assertThat(rules().keyOf("콜라비")).isEmpty();
	}

}
