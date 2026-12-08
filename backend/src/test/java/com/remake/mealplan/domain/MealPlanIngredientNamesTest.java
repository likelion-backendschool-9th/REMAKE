package com.remake.mealplan.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.remake.ingredient.domain.IngredientCategoryCode;

// 식단표 요리 고르기의 재료 이름 규칙(#707). 작은 사전으로 본다(실제 사전처럼 계란 → 달걀 동의어를 둔다).
class MealPlanIngredientNamesTest {

	private final MealPlanIngredientNames names = new MealPlanIngredientNames(rules());

	private static MealPlanCombinationRules rules() {
		Map<String, IngredientCategoryCode> catalog = new LinkedHashMap<>();
		catalog.put("쌀", IngredientCategoryCode.GRAIN);
		catalog.put("달걀", IngredientCategoryCode.DAIRY_EGG);
		catalog.put("계란", IngredientCategoryCode.DAIRY_EGG);
		catalog.put("돼지고기", IngredientCategoryCode.MEAT);
		catalog.put("두부", IngredientCategoryCode.BEAN_TOFU);
		catalog.put("양파", IngredientCategoryCode.VEGETABLE);
		catalog.put("버섯", IngredientCategoryCode.VEGETABLE);
		catalog.put("느타리버섯", IngredientCategoryCode.VEGETABLE);
		catalog.put("간장", IngredientCategoryCode.SEASONING);
		catalog.put("쇠고기", IngredientCategoryCode.MEAT);
		catalog.put("계란장조림", IngredientCategoryCode.SIDE_DISH);
		catalog.put("배추", IngredientCategoryCode.VEGETABLE);
		catalog.put("상추", IngredientCategoryCode.VEGETABLE);
		return new MealPlanCombinationRules(catalog, Map.of("계란", "달걀", "돈육", "돼지고기", "소고기", "쇠고기"), Map.of(),
				Map.of(),
				Set.of());
	}

	@Test
	void 기준_이름은_공백을_지우고_계란_달걀은_계란_양념_다른_표기는_기준_양념_그_밖은_사전_동의어다() {
		assertThat(names.canonical("  양파 ")).isEqualTo("양파");
		// 사전 동의어(계란 → 달걀)보다 계란 규칙이 먼저다
		assertThat(names.canonical("달걀")).isEqualTo("계란");
		assertThat(names.canonical("계란")).isEqualTo("계란");
		assertThat(names.canonical("진간장")).isEqualTo("간장");
		assertThat(names.canonical("국간장")).isEqualTo("간장");
		assertThat(names.canonical("참깨")).isEqualTo("깨");
		assertThat(names.canonical("통깨")).isEqualTo("깨");
		assertThat(names.canonical(" 돈육")).isEqualTo("돼지고기");
		assertThat(names.canonical("우리집 소스")).isEqualTo("우리집 소스");
	}

	@Test
	void 기준_이름이_같거나_2글자_이상_요리_재료_이름이_냉장고_이름에_들어_있으면_같은_재료다() {
		assertThat(names.matches("양파", " 양파")).isTrue();
		assertThat(names.matches("계란", "달걀")).isTrue();
		assertThat(names.matches("돼지고기", "돈육")).isTrue();
		assertThat(names.matches("버섯", "느타리버섯")).isTrue();
		// 방향이 있다: 냉장고 이름이 요리 재료 이름에 들어 있는 것은 보지 않는다
		assertThat(names.matches("느타리버섯", "버섯")).isFalse();
		// 1글자 이름은 들어 있는지 보지 않는다
		assertThat(names.matches("파", "대파")).isFalse();
		assertThat(names.matches("양파", "두부")).isFalse();
	}

	@Test
	void 쌀_계란_기본_양념_단백질_재료를_기준_이름으로_가린다() {
		assertThat(names.isRice(" 쌀")).isTrue();
		assertThat(names.isRice("현미")).isFalse();
		assertThat(names.isEgg("달걀")).isTrue();
		assertThat(names.isEgg("메추리알")).isFalse();
		assertThat(names.isBasicSeasoning("진간장")).isTrue();
		assertThat(names.isBasicSeasoning("참깨")).isTrue();
		assertThat(names.isBasicSeasoning("굴소스")).isFalse();
		assertThat(names.isBasicSeasoning("국간장")).isTrue();
		assertThat(MealPlanIngredientNames.BASIC_SEASONINGS).hasSize(11);
		assertThat(names.isProtein("돼지고기")).isTrue();
		assertThat(names.isProtein("돈육")).isTrue();
		assertThat(names.isProtein("달걀")).isTrue();
		assertThat(names.isProtein("두부")).isFalse();
		assertThat(names.isProtein("양파")).isFalse();
	}

	@Test
	void 단백질_재료_목록도_기준_이름으로_비교해_사전_동의어가_바꾼_이름도_맞는다() {
		// 사전 동의어가 소고기 → 쇠고기라 목록의 "소고기"를 그대로 비교하면 둘 다 false였다
		assertThat(names.canonical("소고기")).isEqualTo("쇠고기");
		assertThat(names.isProtein("소고기")).isTrue();
		assertThat(names.isProtein("쇠고기")).isTrue();
	}

	@Test
	void 사전_카테고리는_기준_이름으로_찾고_사전에_없으면_비어_있다() {
		assertThat(names.categoryOf("양파")).contains(IngredientCategoryCode.VEGETABLE);
		assertThat(names.categoryOf("돈육")).contains(IngredientCategoryCode.MEAT);
		assertThat(names.categoryOf("달걀")).contains(IngredientCategoryCode.DAIRY_EGG);
		assertThat(names.categoryOf("진간장")).contains(IngredientCategoryCode.SEASONING);
		assertThat(names.categoryOf("우리집 소스")).isEmpty();
	}

	@Test
	void 사전에_없으면_요리_목록의_카테고리_표를_보고_사전에_있으면_사전이_먼저다() {
		MealPlanIngredientNames withTable = new MealPlanIngredientNames(rules(),
				Map.of("냉면", IngredientCategoryCode.GRAIN, "양파", IngredientCategoryCode.ETC));

		assertThat(withTable.categoryOf(" 냉면 ")).contains(IngredientCategoryCode.GRAIN);
		assertThat(withTable.categoryOf("양파")).contains(IngredientCategoryCode.VEGETABLE);
		assertThat(withTable.categoryOf("우리집 소스")).isEmpty();
		assertThat(names.categoryOf("냉면")).isEmpty();
	}

	@Test
	void 사전_이름인지_본다() {
		assertThat(names.isDictionaryName("양파")).isTrue();
		assertThat(names.isDictionaryName("돈육")).isTrue();
		assertThat(names.isDictionaryName("우리집 소스")).isFalse();
	}

	@Test
	void 냉장고_줄에_붙일_때는_같은_이름이거나_같은_카테고리에서_포함으로_맞고_막는_짝은_아니다() {
		assertThat(names.sameName("달걀", " 계란 ")).isTrue();
		assertThat(names.contains("버섯", "느타리버섯", IngredientCategoryCode.VEGETABLE)).isTrue();
		// 카테고리가 다르면 포함이어도 다른 재료(계란 ↔ 계란장조림), 카테고리를 모르면 맞추지 않음
		assertThat(names.contains("계란", "계란장조림", IngredientCategoryCode.SIDE_DISH)).isFalse();
		assertThat(names.contains("버섯", "느타리버섯", null)).isFalse();
		// 같은 카테고리여도 막는 짝(배추 ↔ 양배추·방울양배추, 상추 ↔ 양상추). 사용자 입력 이름도 낱말로 막음
		assertThat(names.contains("배추", "양배추", IngredientCategoryCode.VEGETABLE)).isFalse();
		assertThat(names.contains("배추", "방울양배추", IngredientCategoryCode.VEGETABLE)).isFalse();
		assertThat(names.contains("배추", "양배추 반통", IngredientCategoryCode.VEGETABLE)).isFalse();
		assertThat(names.contains("배추", "알배추", IngredientCategoryCode.VEGETABLE)).isTrue();
		assertThat(names.contains("상추", "양상추", IngredientCategoryCode.VEGETABLE)).isFalse();
		// 같은 이름이면 카테고리와 상관없이 맞음
		assertThat(names.matches("계란", "달걀", IngredientCategoryCode.SIDE_DISH)).isTrue();
	}
}
