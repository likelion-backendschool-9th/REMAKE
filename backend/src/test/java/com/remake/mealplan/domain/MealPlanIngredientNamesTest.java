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

	/** 실제 사전처럼 고기·해산물 무리와 고기가 아닌 무리(김치)를 둔 사전(#746). */
	private static MealPlanIngredientNames grouped() {
		Map<String, IngredientCategoryCode> catalog = new LinkedHashMap<>();
		catalog.put("돼지고기", IngredientCategoryCode.MEAT);
		catalog.put("쇠고기", IngredientCategoryCode.MEAT);
		catalog.put("닭고기", IngredientCategoryCode.MEAT);
		catalog.put("닭가슴살", IngredientCategoryCode.MEAT);
		catalog.put("새우", IngredientCategoryCode.SEAFOOD);
		catalog.put("김치", IngredientCategoryCode.SIDE_DISH);
		Map<String, String> groups = new LinkedHashMap<>();
		List.of("돼지고기", "삼겹살", "목살", "다짐육", "돼지갈비", "앞다리살").forEach(n -> groups.put(n, "돼지고기"));
		List.of("쇠고기", "한우", "차돌박이", "다진 소고기", "불고기", "소불고기").forEach(n -> groups.put(n, "쇠고기"));
		List.of("닭고기", "닭가슴살", "닭다리").forEach(n -> groups.put(n, "닭고기"));
		List.of("새우", "대하").forEach(n -> groups.put(n, "새우"));
		List.of("김치", "깍두기").forEach(n -> groups.put(n, "김치"));
		// 실제 사전처럼 카테고리가 없는 무리(면)도 둔다
		List.of("면", "국수").forEach(n -> groups.put(n, "면"));
		return new MealPlanIngredientNames(new MealPlanCombinationRules(catalog, Map.of("소고기", "쇠고기"), Map.of(),
				groups, Set.of()));
	}

	@Test
	void 냉장고_부위_이름은_고기_해산물_무리의_넓은_이름에_붙는다() {
		MealPlanIngredientNames names = grouped();
		IngredientCategoryCode meat = IngredientCategoryCode.MEAT;

		assertThat(names.inPartGroup("돼지고기", "삼겹살", meat)).isTrue();
		assertThat(names.inPartGroup("돼지고기", "목살", meat)).isTrue();
		assertThat(names.inPartGroup("닭고기", "닭가슴살", meat)).isTrue();
		assertThat(names.inPartGroup("새우", "대하", IngredientCategoryCode.SEAFOOD)).isTrue();
		// 요리 쪽 소고기는 동의어로 쇠고기가 되어도 붙고, 무리 이름과 공백이 달라도 붙는다
		assertThat(names.inPartGroup("소고기", "다진 소고기", meat)).isTrue();
		assertThat(names.inPartGroup("소고기", " 다진소고기 ", meat)).isTrue();
		assertThat(names.inPartGroup("소고기", "한우", meat)).isTrue();
		// 무리 이름이 들어 있는 사용자 입력 이름도 그 무리(동의어 표기 소고기 포함)
		assertThat(names.inPartGroup("돼지고기", "대패삼겹살", meat)).isTrue();
		assertThat(names.inPartGroup("소고기", "소고기 등심", meat)).isTrue();
		assertThat(names.matches("돼지고기", "삼겹살", meat)).isTrue();
	}

	@Test
	void 부위_무리는_한쪽만_맞고_카테고리가_다르거나_무리가_섞이거나_고기가_아닌_무리면_맞지_않는다() {
		MealPlanIngredientNames names = grouped();
		IngredientCategoryCode meat = IngredientCategoryCode.MEAT;

		// 넓은 이름 → 부위는 맞지 않음(냉장고 닭고기가 요리의 닭가슴살을 채우지 않음), 다른 무리끼리도 아님
		assertThat(names.inPartGroup("닭가슴살", "닭고기", meat)).isFalse();
		assertThat(names.inPartGroup("돼지고기", "차돌박이", meat)).isFalse();
		// 카테고리가 다르거나 모르면 맞지 않음(가공품·반찬)
		assertThat(names.inPartGroup("닭고기", "닭가슴살", IngredientCategoryCode.PROCESSED)).isFalse();
		assertThat(names.inPartGroup("돼지고기", "삼겹살", null)).isFalse();
		// 양념된 고기(불고기·양념)와 뼈(사골·뼈)는 무리에 있어도 붙지 않음(담당 결정, #746 리뷰)
		assertThat(names.inPartGroup("소고기", "불고기", meat)).isFalse();
		assertThat(names.inPartGroup("소고기", "소불고기", meat)).isFalse();
		assertThat(names.inPartGroup("소고기", "한우 불고기", meat)).isFalse();
		assertThat(names.inPartGroup("돼지고기", "양념돼지갈비", meat)).isFalse();
		assertThat(names.inPartGroup("소고기", "한우사골", meat)).isFalse();
		assertThat(names.inPartGroup("돼지고기", "돼지 등뼈", meat)).isFalse();
		// 김치 무리(깍두기)는 쓰지 않음
		assertThat(names.inPartGroup("김치", "깍두기", IngredientCategoryCode.SIDE_DISH)).isFalse();
		// 이름이 같으면 무리가 아니라 같은 이름으로 본다
		assertThat(names.inPartGroup("돼지고기", "돼지고기", meat)).isFalse();
		assertThat(names.sameName("돼지고기", "돼지고기")).isTrue();
	}

	@Test
	void 동물_없는_부위는_이름이_같을_때만_돼지고기이고_동물_이름이_붙으면_그_동물_무리다() {
		MealPlanIngredientNames names = grouped();
		IngredientCategoryCode meat = IngredientCategoryCode.MEAT;

		// 사전대로 이름이 같으면 돼지고기, 돼지가 붙어도 돼지고기
		assertThat(names.inPartGroup("돼지고기", "다짐육", meat)).isTrue();
		assertThat(names.inPartGroup("돼지고기", "목살", meat)).isTrue();
		assertThat(names.inPartGroup("돼지고기", "돼지 다짐육", meat)).isTrue();
		assertThat(names.inPartGroup("돼지고기", "돼지목살", meat)).isTrue();
		// 다른 동물이 붙으면 돼지고기가 아님(#746 리뷰: 소 다짐육으로 제육볶음이 나왔음)
		for (String name : List.of("소 다짐육", "소다짐육", "한우 다짐육", "소고기 다짐육", "닭 다짐육", "오리 다짐육", "닭목살",
				"오리목살", "소목살", "국내산 다짐육")) {
			assertThat(names.inPartGroup("돼지고기", name, meat)).as(name).isFalse();
		}
		// 그 동물의 무리로 붙음
		for (String name : List.of("소 다짐육", "소다짐육", "한우 다짐육", "소고기 다짐육", "국내산 한우 다짐육", "소목살")) {
			assertThat(names.inPartGroup("소고기", name, meat)).as(name).isTrue();
		}
		assertThat(names.inPartGroup("닭고기", "닭 다짐육", meat)).isTrue();
		assertThat(names.inPartGroup("닭고기", "닭목살", meat)).isTrue();
		// 무리가 없는 동물은 어느 무리도 아님
		assertThat(names.inPartGroup("닭고기", "오리목살", meat)).isFalse();
		assertThat(names.inPartGroup("소고기", "오리 다짐육", meat)).isFalse();
		// 포함으로 찾은 무리와 다른 동물 이름이 있으면 정하지 않음
		assertThat(names.inPartGroup("돼지고기", "오리 삼겹살", meat)).isFalse();
		assertThat(names.inPartGroup("돼지고기", "닭 삼겹살", meat)).isFalse();
		// 한 글자 소는 다른 낱말에 흔해 포함 검사에서 보지 않음(소금에 절인 삼겹살 같은 이름도 돼지고기)
		assertThat(names.inPartGroup("돼지고기", "소금삼겹살", meat)).isTrue();
	}

	@Test
	void 앞다리살도_동물_없는_부위이고_한_글자_동물에_공백이_붙어_시작하면_다른_동물이다() {
		MealPlanIngredientNames names = grouped();
		IngredientCategoryCode meat = IngredientCategoryCode.MEAT;

		// 앞다리살은 소·돼지 모두 쓰는 부위(#746 리뷰): 이름이 같거나 돼지·한돈이 붙으면 돼지고기, 소가 붙으면 쇠고기
		for (String name : List.of("앞다리살", "돼지 앞다리살", "한돈 앞다리살", "한돈 목살", "한돈 삼겹살")) {
			assertThat(names.inPartGroup("돼지고기", name, meat)).as(name).isTrue();
		}
		for (String name : List.of("소 앞다리살", "소앞다리살", "한우 앞다리살", "소고기 앞다리살")) {
			assertThat(names.inPartGroup("돼지고기", name, meat)).as(name).isFalse();
			assertThat(names.inPartGroup("소고기", name, meat)).as(name).isTrue();
		}
		assertThat(names.inPartGroup("돼지고기", "양 앞다리살", meat)).isFalse();
		// 한 글자 동물 + 공백으로 시작하면 다른 동물(소 삼겹살·양 삼겹살은 돼지고기 아님)
		assertThat(names.inPartGroup("돼지고기", "소 삼겹살", meat)).isFalse();
		assertThat(names.inPartGroup("돼지고기", "양 삼겹살", meat)).isFalse();
		assertThat(names.inPartGroup("돼지고기", "쇠 삼겹살", meat)).isFalse();
		// 쇠고기 무리 이름에 소가 붙은 것은 그대로 쇠고기
		assertThat(names.inPartGroup("소고기", "소 차돌박이", meat)).isTrue();
	}
}
