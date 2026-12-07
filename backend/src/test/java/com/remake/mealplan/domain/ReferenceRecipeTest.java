package com.remake.mealplan.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.user.domain.AllergenCode;

class ReferenceRecipeTest {

	private static final AllergenIngredients NONE = AllergenIngredients.of(List.of());

	/** 작은 사전: 계란은 달걀로 맞추고, 간장은 양념이라 세지 않는다. */
	private static MealPlanCombinationRules rules() {
		Map<String, IngredientCategoryCode> catalog = new LinkedHashMap<>();
		catalog.put("양파", IngredientCategoryCode.VEGETABLE);
		catalog.put("감자", IngredientCategoryCode.VEGETABLE);
		catalog.put("두부", IngredientCategoryCode.BEAN_TOFU);
		catalog.put("돼지고기", IngredientCategoryCode.MEAT);
		catalog.put("달걀", IngredientCategoryCode.DAIRY_EGG);
		catalog.put("계란", IngredientCategoryCode.DAIRY_EGG);
		catalog.put("새우", IngredientCategoryCode.SEAFOOD);
		catalog.put("간장", IngredientCategoryCode.SEASONING);
		catalog.put("김치", IngredientCategoryCode.SIDE_DISH);
		return new MealPlanCombinationRules(catalog, Map.of("계란", "달걀"), Map.of(), Map.of(), Set.of(), Set.of(),
				List.of(), Set.of(), Set.of(), Set.of(), Map.of());
	}

	private static ReferenceRecipe recipe(String title, String... names) {
		return new ReferenceRecipe(title, List.of(names));
	}

	@Test
	void 냉장고_재료와_겹친_종류가_많은_순이고_같으면_후보_순서를_지킨다() {
		ReferenceRecipe one = recipe("감자조림", "감자", "간장");
		ReferenceRecipe two = recipe("돼지고기 감자볶음", "돼지고기", "감자");
		ReferenceRecipe otherOne = recipe("두부부침", "두부");
		ReferenceRecipe none = recipe("양파볶음", "양파");

		List<ReferenceRecipe> selected = ReferenceRecipe.select(List.of(one, none, two, otherOne),
				List.of("감자", "돼지고기", "두부"), rules(), NONE, 3);

		assertThat(selected).extracting(ReferenceRecipe::title).containsExactly("돼지고기 감자볶음", "감자조림", "두부부침");
	}

	@Test
	void 고른_레시피의_재료는_원문_대신_재료_사전_이름만_담는다() {
		// 공유한 회원이 냉장고에 직접 적은 이름이 레시피 재료에 남아 있어도 다른 회원의 프롬프트에 원문이 들어가지 않게 한다
		ReferenceRecipe typed = recipe("김치찌개", "엄마표 김치", "계란", "간장", "우리집 비법소스", "김치");

		List<ReferenceRecipe> selected = ReferenceRecipe.select(List.of(typed), List.of("김치"), rules(), NONE, 3);

		assertThat(selected).containsExactly(new ReferenceRecipe("김치찌개", List.of("김치", "달걀")));
	}

	@Test
	void 제목에_재료_원문이_들어_있으면_제목을_빼고_재료만_담는다() {
		// AI가 냉장고에 적힌 이름을 그대로 넣어 지은 제목은 원문이 섞이므로 빼고, 사전 이름만 든 제목은 그대로 둔다
		ReferenceRecipe typedInTitle = recipe("엄마표 김치찌개", "엄마표 김치", "돼지고기");
		ReferenceRecipe typedInParentheses = recipe("햇감자 조림", "햇감자(직접 입력)", "간장");
		ReferenceRecipe unmatchedInTitle = recipe("우리집비법소스 두부조림", "두부", "우리집 비법소스");
		ReferenceRecipe typedNotInTitle = recipe("돼지고기 김치찌개", "엄마표 김치", "돼지고기");
		ReferenceRecipe dictionaryOnly = recipe("간장 계란 감자조림", "감자", "계란", "간장");

		List<ReferenceRecipe> selected = ReferenceRecipe.select(
				List.of(typedInTitle, typedInParentheses, unmatchedInTitle, typedNotInTitle, dictionaryOnly),
				List.of("김치", "돼지고기", "감자", "두부"), rules(), NONE, 5);

		// 제목이 빠진 것끼리는 같은 제목 검사를 하지 않는다
		assertThat(selected).containsExactly(new ReferenceRecipe(null, List.of("김치", "돼지고기")),
				new ReferenceRecipe("돼지고기 김치찌개", List.of("김치", "돼지고기")),
				new ReferenceRecipe(null, List.of("감자")),
				new ReferenceRecipe(null, List.of("두부")),
				new ReferenceRecipe("간장 계란 감자조림", List.of("감자", "달걀")));
	}

	@Test
	void 사전_이름으로_맞추고_양념만_겹치면_고르지_않는다() {
		ReferenceRecipe egg = recipe("계란말이", "계란");
		ReferenceRecipe seasoning = recipe("간장 양념", "간장");

		List<ReferenceRecipe> selected = ReferenceRecipe.select(List.of(seasoning, egg), List.of("달걀", "간장"),
				rules(), NONE, 3);

		assertThat(selected).containsExactly(new ReferenceRecipe("계란말이", List.of("달걀")));
	}

	@Test
	void 제목이나_재료에_제외_재료가_있으면_빼고_같은_제목은_하나만_넣고_최대_개수를_지킨다() {
		AllergenIngredients shrimp = AllergenIngredients.of(List.of(AllergenCode.SHRIMP));
		ReferenceRecipe byIngredient = recipe("양파볶음", "양파", "새우");
		ReferenceRecipe byTitle = recipe("새우 감자전", "감자");
		ReferenceRecipe first = recipe("감자국", "감자");
		ReferenceRecipe sameTitle = recipe("감자국", "감자", "양파");
		ReferenceRecipe second = recipe("양파 감자볶음", "양파", "감자");
		ReferenceRecipe third = recipe("감자전", "감자");

		List<ReferenceRecipe> selected = ReferenceRecipe.select(
				List.of(byIngredient, byTitle, first, sameTitle, third), List.of("감자", "양파"), rules(), shrimp, 3);
		// 같은 제목 "감자국"은 겹친 수가 많은 sameTitle(감자·양파)만 남는다
		assertThat(selected).containsExactly(new ReferenceRecipe("감자국", List.of("감자", "양파")),
				new ReferenceRecipe("감자전", List.of("감자")));

		assertThat(ReferenceRecipe.select(List.of(first, second, third), List.of("감자", "양파"), rules(), NONE, 2))
				.extracting(ReferenceRecipe::title).containsExactly("양파 감자볶음", "감자국");
	}

	@Test
	void 냉장고_재료가_사전에_없거나_후보가_없으면_빈_목록이다() {
		assertThat(ReferenceRecipe.select(List.of(recipe("감자국", "감자")), List.of("콜라"), rules(), NONE, 3))
				.isEmpty();
		assertThat(ReferenceRecipe.select(List.of(), List.of("감자"), rules(), NONE, 3)).isEmpty();
	}
}
