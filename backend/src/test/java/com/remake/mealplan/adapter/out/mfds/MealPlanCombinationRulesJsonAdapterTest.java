package com.remake.mealplan.adapter.out.mfds;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.mealplan.domain.MealPlanCombinationRules;
import com.remake.mealplan.domain.MealPlanIngredientNames;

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
	 * 한쪽 규칙만 고치면 여기서 깨진다. 공유 레시피 연결(후속 이슈)에서 keyOf를 쓴다.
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

	/** 실제 사전의 무리로 냉장고 부위 이름이 넓은 이름 요리 재료에 붙는다(#746). 카테고리 없는 무리(면·파)가 있어도 만들어진다. */
	@Test
	void 실제_사전_무리로_고기_부위가_넓은_이름에_붙는다() {
		MealPlanIngredientNames names = new MealPlanIngredientNames(rules);
		IngredientCategoryCode meat = IngredientCategoryCode.MEAT;

		SoftAssertions soft = new SoftAssertions();
		for (String part : List.of("삼겹살", "목살", "앞다리살", "돼지갈비", "다짐육")) {
			soft.assertThat(names.matches("돼지고기", part, meat)).as(part).isTrue();
		}
		for (String part : List.of("한우", "소갈비", "차돌박이", "소고기국거리", "다진 소고기")) {
			soft.assertThat(names.matches("소고기", part, meat)).as(part).isTrue();
		}
		for (String part : List.of("닭가슴살", "닭다리", "닭다리살", "닭날개", "닭봉", "통닭")) {
			soft.assertThat(names.matches("닭고기", part, meat)).as(part).isTrue();
		}
		soft.assertThat(names.matches("새우", "대하", IngredientCategoryCode.SEAFOOD)).isTrue();
		// 동물 없는 부위에 다른 동물이 붙으면 그 동물 무리(#746 리뷰)
		for (String name : List.of("소 다짐육", "소다짐육", "닭 다짐육", "오리 다짐육", "닭목살", "오리목살", "소목살",
				"소 앞다리살", "소앞다리살", "양 앞다리살", "소 삼겹살", "양 삼겹살")) {
			soft.assertThat(names.matches("돼지고기", name, meat)).as(name).isFalse();
		}
		for (String name : List.of("소 다짐육", "한우 다짐육", "소고기 다짐육", "소목살", "소 앞다리살", "한우 앞다리살")) {
			soft.assertThat(names.matches("소고기", name, meat)).as(name).isTrue();
		}
		soft.assertThat(names.matches("닭고기", "닭 다짐육", meat)).isTrue();
		soft.assertThat(names.matches("닭고기", "닭목살", meat)).isTrue();
		for (String name : List.of("앞다리살", "돼지 앞다리살", "한돈 앞다리살", "한돈 목살")) {
			soft.assertThat(names.matches("돼지고기", name, meat)).as(name).isTrue();
		}
		// 양념된 고기·뼈, 고기가 아닌 무리는 붙지 않음
		soft.assertThat(names.matches("소고기", "불고기", meat)).isFalse();
		soft.assertThat(names.matches("소고기", "소불고기", meat)).isFalse();
		soft.assertThat(names.matches("돼지고기", "양념돼지갈비", meat)).isFalse();
		soft.assertThat(names.matches("소고기", "한우사골", meat)).isFalse();
		soft.assertThat(names.matches("김치", "깍두기", IngredientCategoryCode.SIDE_DISH)).isFalse();
		soft.assertThat(names.matches("국수", "라면", IngredientCategoryCode.GRAIN)).isFalse();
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
