package com.remake.mealplan.adapter.out.mfds;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.InputStream;
import java.util.Map;
import java.util.Optional;

import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.mealplan.domain.MealPlanCombinationRules;

import tools.jackson.databind.json.JsonMapper;

/** 실제 combination-check.json으로 재료 사전을 읽는다(#707 구조2는 사전 부분만 쓴다). */
class MealPlanCombinationRulesJsonAdapterTest {

	/** 스크립트가 만든 판정 비교용 기대값. 고치지 말고 스크립트를 다시 돌린다. */
	private static final String EXPECTED = "mfds/combination-check-expected.json";

	private static MealPlanCombinationRules rules;

	@BeforeAll
	static void load() {
		rules = MealPlanCombinationRulesJsonAdapter.read(JsonMapper.builder().build(),
				MealPlanCombinationRulesJsonAdapter.RESOURCE);
	}

	@Test
	void 실제_파일을_읽는다() {
		assertThat(rules.catalog()).hasSizeGreaterThan(300).containsEntry("대파", IngredientCategoryCode.VEGETABLE);
		assertThat(rules.synonyms()).containsEntry("소고기", "쇠고기");
		assertThat(rules.skippedNames()).contains("물");
	}

	/**
	 * 정리 스크립트(파이썬)와 같은 검사 키인지: 스크립트가 식약처 재료 이름 전부·예시 이름의 검사 키를 test resources에 써 둔다.
	 * 한쪽 규칙만 고치면 여기서 깨진다. 공유 레시피 재료 맞추기(SharedDishEstimator)가 keyOf를 쓴다.
	 */
	@Test
	void 정리_스크립트와_검사_키가_같다() throws Exception {
		Expected expected;
		try (InputStream in = new ClassPathResource(EXPECTED).getInputStream()) {
			expected = JsonMapper.builder().build().readValue(in, Expected.class);
		}
		assertThat(expected.keys()).hasSizeGreaterThan(1000);
		SoftAssertions soft = new SoftAssertions();
		expected.keys().forEach((name, key) -> soft.assertThat(rules.keyOf(name)).as(name)
				.isEqualTo(Optional.ofNullable(key)));
		soft.assertAll();
	}

	/** 기대값 파일에서 검사 키만 읽는다(구조1 조합 검사·이름 고치기 기대값은 파일에 남아 있어도 읽지 않음). */
	record Expected(Map<String, String> keys) {
	}

	@Test
	void 파일이_없으면_앱이_뜨지_않게_예외를_던진다() {
		assertThatThrownBy(() -> MealPlanCombinationRulesJsonAdapter.read(JsonMapper.builder().build(),
				"mfds/none.json")).isInstanceOf(IllegalStateException.class);
	}
}
