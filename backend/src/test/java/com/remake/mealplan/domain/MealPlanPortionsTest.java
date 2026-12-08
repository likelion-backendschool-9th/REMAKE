package com.remake.mealplan.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.mealplan.domain.MealPlanPortions.Role;
import com.remake.mealplan.domain.MealPlanPortions.Serving;

// 재료 n인분 양 표(#707). 카테고리는 실제 사전(combination-check.json)과 같게 둔 작은 사전으로 본다.
class MealPlanPortionsTest {

	private static final Serving BALANCED_1 = new Serving(MealPurpose.BALANCED, 1, false);
	private static final Serving HIGH_PROTEIN_1 = new Serving(MealPurpose.HIGH_PROTEIN, 1, false);

	private final MealPlanPortions portions = new MealPlanPortions(new MealPlanIngredientNames(rules()));

	private static MealPlanCombinationRules rules() {
		Map<String, IngredientCategoryCode> catalog = new LinkedHashMap<>();
		catalog.put("쌀", IngredientCategoryCode.GRAIN);
		catalog.put("계란", IngredientCategoryCode.DAIRY_EGG);
		catalog.put("달걀", IngredientCategoryCode.DAIRY_EGG);
		catalog.put("두부", IngredientCategoryCode.BEAN_TOFU);
		catalog.put("순두부", IngredientCategoryCode.BEAN_TOFU);
		catalog.put("돼지고기", IngredientCategoryCode.MEAT);
		catalog.put("고등어", IngredientCategoryCode.SEAFOOD);
		catalog.put("오징어", IngredientCategoryCode.SEAFOOD);
		catalog.put("참치캔", IngredientCategoryCode.SEAFOOD);
		catalog.put("통조림햄", IngredientCategoryCode.PROCESSED);
		catalog.put("식빵", IngredientCategoryCode.GRAIN);
		catalog.put("간장", IngredientCategoryCode.SEASONING);
		catalog.put("케첩", IngredientCategoryCode.SEASONING);
		catalog.put("깨", IngredientCategoryCode.SEASONING);
		catalog.put("마늘", IngredientCategoryCode.VEGETABLE);
		catalog.put("양파", IngredientCategoryCode.VEGETABLE);
		catalog.put("양배추", IngredientCategoryCode.VEGETABLE);
		catalog.put("감자", IngredientCategoryCode.VEGETABLE);
		catalog.put("대파", IngredientCategoryCode.VEGETABLE);
		catalog.put("배추김치", IngredientCategoryCode.SIDE_DISH);
		catalog.put("소면", IngredientCategoryCode.GRAIN);
		catalog.put("떡국떡", IngredientCategoryCode.GRAIN);
		catalog.put("우유", IngredientCategoryCode.DAIRY_EGG);
		catalog.put("그릭요거트", IngredientCategoryCode.DAIRY_EGG);
		catalog.put("오트밀", IngredientCategoryCode.GRAIN);
		catalog.put("치즈", IngredientCategoryCode.DAIRY_EGG);
		return new MealPlanCombinationRules(catalog, Map.of("돈육", "돼지고기"), Map.of(), Map.of(), Set.of(), Set.of(),
				List.of(), Set.of(), Set.of(), Set.of(), Map.of());
	}

	/** 사전 카테고리로 본 양 */
	private Optional<BigDecimal> amount(String name, IngredientUnit unit, Role role, Serving serving) {
		return portions.amount(name, null, unit, role, serving);
	}

	private void assertAmount(String name, IngredientUnit unit, Role role, Serving serving, String expected) {
		assertThat(amount(name, unit, role, serving)).as("%s %s %s %s", name, unit, role, serving)
				.hasValueSatisfying(value -> assertThat(value).isEqualByComparingTo(expected));
	}

	private void assertEmpty(String name, IngredientUnit unit, Role role, Serving serving) {
		assertThat(amount(name, unit, role, serving)).as("%s %s %s", name, unit, role).isEmpty();
	}

	@Test
	void 쌀은_1인분_80g이고_죽은_40g이며_목적과_역할에_상관없다() {
		Serving two = new Serving(MealPurpose.BALANCED, 2, false);
		assertAmount("쌀", IngredientUnit.G, Role.REQUIRED, two, "160");
		assertAmount("쌀", IngredientUnit.KG, Role.REQUIRED, two, "0.16");
		assertAmount("쌀", IngredientUnit.G, Role.REQUIRED, new Serving(MealPurpose.BALANCED, 2, true), "80");
		assertAmount("쌀", IngredientUnit.KG, Role.SIDE, new Serving(MealPurpose.BALANCED, 1, true), "0.04");
		assertAmount("쌀", IngredientUnit.G, Role.REQUIRED, HIGH_PROTEIN_1, "80");
		assertAmount("쌀", IngredientUnit.G, Role.SIDE, BALANCED_1, "80");
		assertEmpty("쌀", IngredientUnit.EA, Role.REQUIRED, BALANCED_1);
		assertEmpty("쌀", IngredientUnit.PACK, Role.REQUIRED, BALANCED_1);
	}

	@Test
	void 계란은_1개_50g이고_고단백_필수만_2개_100g이다() {
		assertAmount("계란", IngredientUnit.EA, Role.REQUIRED, BALANCED_1, "1");
		assertAmount("달걀", IngredientUnit.G, Role.REQUIRED, BALANCED_1, "50");
		assertAmount("계란", IngredientUnit.EA, Role.REQUIRED, new Serving(MealPurpose.HIGH_PROTEIN, 2, false), "4");
		assertAmount("계란", IngredientUnit.G, Role.REQUIRED, HIGH_PROTEIN_1, "100");
		// 곁재료는 고단백이어도 그대로이고 절반으로 줄이지도 않는다
		assertAmount("계란", IngredientUnit.EA, Role.SIDE, HIGH_PROTEIN_1, "1");
		assertAmount("계란", IngredientUnit.EA, Role.SIDE, BALANCED_1, "1");
		assertEmpty("계란", IngredientUnit.PACK, Role.REQUIRED, BALANCED_1);
	}

	@Test
	void 두부는_0점3모_90g이고_고단백_필수는_소수_그대로_1점5배다() {
		assertAmount("두부", IngredientUnit.PACK, Role.REQUIRED, BALANCED_1, "0.3");
		assertAmount("순두부", IngredientUnit.EA, Role.REQUIRED, BALANCED_1, "0.3");
		assertAmount("두부", IngredientUnit.G, Role.REQUIRED, BALANCED_1, "90");
		assertAmount("두부", IngredientUnit.KG, Role.REQUIRED, BALANCED_1, "0.09");
		assertAmount("두부", IngredientUnit.PACK, Role.REQUIRED, HIGH_PROTEIN_1, "0.45");
		assertAmount("두부", IngredientUnit.PACK, Role.REQUIRED, new Serving(MealPurpose.HIGH_PROTEIN, 3, false), "1.35");
		assertAmount("두부", IngredientUnit.G, Role.REQUIRED, HIGH_PROTEIN_1, "135");
		assertAmount("두부", IngredientUnit.PACK, Role.SIDE, BALANCED_1, "0.3");
		assertEmpty("두부", IngredientUnit.BUNCH, Role.REQUIRED, BALANCED_1);
	}

	@Test
	void 조금만_쓰는_것은_G_KG일_때만_그_값이고_다른_단위는_다음_줄로_간다() {
		assertAmount("마늘", IngredientUnit.G, Role.SIDE, BALANCED_1, "5");
		assertAmount("마늘", IngredientUnit.KG, Role.SIDE, BALANCED_1, "0.005");
		assertAmount("치즈", IngredientUnit.G, Role.REQUIRED, BALANCED_1, "20");
		// 양념 줄보다 먼저 본다(케첩은 양념이지만 15g)
		assertAmount("케첩", IngredientUnit.G, Role.SIDE, BALANCED_1, "15");
		assertAmount("참깨", IngredientUnit.G, Role.SIDE, BALANCED_1, "2");
		// 마늘 개 → 채소 개 0.3, 치즈 장 → 그 밖 1
		assertAmount("마늘", IngredientUnit.EA, Role.SIDE, BALANCED_1, "0.3");
		assertAmount("치즈", IngredientUnit.SHEET, Role.REQUIRED, BALANCED_1, "1");
	}

	@Test
	void 양념은_10g_10ml이고_다른_단위는_역할과_상관없이_빈다() {
		assertAmount("간장", IngredientUnit.ML, Role.SIDE, BALANCED_1, "10");
		assertAmount("간장", IngredientUnit.G, Role.REQUIRED, BALANCED_1, "10");
		assertAmount("간장", IngredientUnit.L, Role.SIDE, BALANCED_1, "0.01");
		assertAmount("간장", IngredientUnit.KG, Role.REQUIRED, BALANCED_1, "0.01");
		assertEmpty("간장", IngredientUnit.EA, Role.REQUIRED, BALANCED_1);
		assertEmpty("간장", IngredientUnit.EA, Role.SIDE, BALANCED_1);
		assertEmpty("깨", IngredientUnit.PACK, Role.SIDE, BALANCED_1);
	}

	@Test
	void 개수_단위_이름별_값과_고단백_반올림_곁재료_절반() {
		assertAmount("오징어", IngredientUnit.EA, Role.REQUIRED, BALANCED_1, "0.5");
		assertAmount("식빵", IngredientUnit.SHEET, Role.REQUIRED, BALANCED_1, "2");
		// 고단백 필수: 1 이상은 1인분 기준 반올림한 정수, 1 미만은 소수 그대로
		assertAmount("참치캔", IngredientUnit.EA, Role.REQUIRED, HIGH_PROTEIN_1, "2");
		assertAmount("참치캔", IngredientUnit.EA, Role.REQUIRED, new Serving(MealPurpose.HIGH_PROTEIN, 3, false), "6");
		assertAmount("오징어", IngredientUnit.EA, Role.REQUIRED, HIGH_PROTEIN_1, "0.75");
		// 고기·해산물이 아니면 고단백이어도 그대로
		assertAmount("통조림햄", IngredientUnit.EA, Role.REQUIRED, HIGH_PROTEIN_1, "0.3");
		// 곁재료는 절반
		assertAmount("오징어", IngredientUnit.EA, Role.SIDE, BALANCED_1, "0.25");
		assertAmount("참치캔", IngredientUnit.EA, Role.SIDE, HIGH_PROTEIN_1, "0.5");
		// 개수 단위가 아니면 고기·해산물 줄
		assertAmount("오징어", IngredientUnit.G, Role.REQUIRED, BALANCED_1, "100");
	}

	@Test
	void 고기_해산물은_100g_고단백_필수는_150g_곁재료는_50g이다() {
		assertAmount("돼지고기", IngredientUnit.G, Role.REQUIRED, BALANCED_1, "100");
		assertAmount("돈육", IngredientUnit.KG, Role.REQUIRED, BALANCED_1, "0.1");
		assertAmount("돼지고기", IngredientUnit.G, Role.REQUIRED, HIGH_PROTEIN_1, "150");
		assertAmount("돼지고기", IngredientUnit.KG, Role.REQUIRED, HIGH_PROTEIN_1, "0.15");
		assertAmount("돼지고기", IngredientUnit.G, Role.SIDE, BALANCED_1, "50");
		assertAmount("돼지고기", IngredientUnit.G, Role.SIDE, HIGH_PROTEIN_1, "50");
		// 개수 단위: 고기 1·해산물 0.5, 고단백 필수는 반올림 2·소수 0.75
		assertAmount("돼지고기", IngredientUnit.PACK, Role.REQUIRED, BALANCED_1, "1");
		assertAmount("돼지고기", IngredientUnit.PACK, Role.REQUIRED, HIGH_PROTEIN_1, "2");
		assertAmount("고등어", IngredientUnit.EA, Role.REQUIRED, BALANCED_1, "0.5");
		assertAmount("고등어", IngredientUnit.EA, Role.REQUIRED, HIGH_PROTEIN_1, "0.75");
		assertAmount("고등어", IngredientUnit.PIECE, Role.SIDE, BALANCED_1, "0.25");
		assertEmpty("돼지고기", IngredientUnit.BUNCH, Role.REQUIRED, BALANCED_1);
		assertEmpty("고등어", IngredientUnit.ML, Role.REQUIRED, BALANCED_1);
		assertEmpty("고등어", IngredientUnit.L, Role.SIDE, BALANCED_1);
	}

	@Test
	void 김치_면_떡_우유_요거트_시리얼은_정한_단위만이고_곁재료도_그대로다() {
		assertAmount("배추김치", IngredientUnit.G, Role.SIDE, BALANCED_1, "100");
		assertAmount("배추김치", IngredientUnit.KG, Role.REQUIRED, BALANCED_1, "0.1");
		assertEmpty("배추김치", IngredientUnit.PACK, Role.REQUIRED, BALANCED_1);
		assertAmount("소면", IngredientUnit.G, Role.REQUIRED, BALANCED_1, "100");
		assertAmount("컵라면", IngredientUnit.EA, Role.SIDE, BALANCED_1, "1");
		assertAmount("면", IngredientUnit.KG, Role.REQUIRED, BALANCED_1, "0.1");
		assertAmount("떡국떡", IngredientUnit.G, Role.SIDE, BALANCED_1, "150");
		assertEmpty("떡국떡", IngredientUnit.PACK, Role.REQUIRED, BALANCED_1);
		assertAmount("우유", IngredientUnit.ML, Role.SIDE, BALANCED_1, "200");
		assertAmount("우유", IngredientUnit.L, Role.REQUIRED, BALANCED_1, "0.2");
		assertAmount("그릭요거트", IngredientUnit.EA, Role.SIDE, BALANCED_1, "1");
		assertAmount("그릭요거트", IngredientUnit.ML, Role.REQUIRED, BALANCED_1, "100");
		assertAmount("오트밀", IngredientUnit.G, Role.SIDE, BALANCED_1, "40");
		assertEmpty("오트밀", IngredientUnit.EA, Role.REQUIRED, BALANCED_1);
	}

	@Test
	void 채소는_곁재료와_필수가_같고_개는_이름으로_나눈다() {
		assertAmount("양파", IngredientUnit.EA, Role.SIDE, BALANCED_1, "0.3");
		assertAmount("양파", IngredientUnit.EA, Role.REQUIRED, BALANCED_1, "0.3");
		assertAmount("양배추", IngredientUnit.EA, Role.SIDE, BALANCED_1, "0.1");
		assertAmount("감자", IngredientUnit.EA, Role.SIDE, BALANCED_1, "0.5");
		assertAmount("대파", IngredientUnit.BUNCH, Role.SIDE, BALANCED_1, "0.1");
		assertAmount("대파", IngredientUnit.PACK, Role.SIDE, BALANCED_1, "0.25");
		assertAmount("양파", IngredientUnit.G, Role.SIDE, BALANCED_1, "50");
		assertAmount("양파", IngredientUnit.KG, Role.SIDE, BALANCED_1, "0.05");
		assertAmount("양파", IngredientUnit.G, Role.REQUIRED, HIGH_PROTEIN_1, "50");
		assertEmpty("양파", IngredientUnit.ML, Role.SIDE, BALANCED_1);
		assertEmpty("양파", IngredientUnit.SHEET, Role.SIDE, BALANCED_1);
	}

	@Test
	void 그_밖은_기본값이고_곁재료는_절반이다() {
		// 사전에 없는 이름은 카테고리를 모르니 그 밖
		assertAmount("소시지", IngredientUnit.G, Role.REQUIRED, BALANCED_1, "100");
		assertAmount("소시지", IngredientUnit.ML, Role.REQUIRED, BALANCED_1, "100");
		assertAmount("소시지", IngredientUnit.L, Role.REQUIRED, BALANCED_1, "0.1");
		assertAmount("소시지", IngredientUnit.EA, Role.REQUIRED, BALANCED_1, "1");
		assertAmount("소시지", IngredientUnit.PACK, Role.REQUIRED, BALANCED_1, "0.5");
		assertAmount("소시지", IngredientUnit.BUNCH, Role.REQUIRED, BALANCED_1, "0.1");
		assertAmount("소시지", IngredientUnit.G, Role.SIDE, BALANCED_1, "50");
		assertAmount("소시지", IngredientUnit.EA, Role.SIDE, BALANCED_1, "0.5");
		assertAmount("소시지", IngredientUnit.PACK, Role.SIDE, BALANCED_1, "0.25");
		// 그 밖은 고단백이어도 그대로
		assertAmount("소시지", IngredientUnit.G, Role.REQUIRED, HIGH_PROTEIN_1, "100");
	}

	@Test
	void 인원을_곱하고_끝의_0을_지우며_정수는_지수_표기가_아니다() {
		Serving three = new Serving(MealPurpose.BALANCED, 3, false);
		assertThat(amount("돼지고기", IngredientUnit.G, Role.REQUIRED, three)).get()
				.extracting(BigDecimal::toPlainString).isEqualTo("300");
		assertThat(amount("돼지고기", IngredientUnit.G, Role.REQUIRED, three)).get()
				.extracting(BigDecimal::scale).isEqualTo(0);
		assertThat(amount("두부", IngredientUnit.PACK, Role.REQUIRED, new Serving(MealPurpose.BALANCED, 10, false))).get()
				.extracting(BigDecimal::toPlainString).isEqualTo("3");
		assertThat(amount("양파", IngredientUnit.EA, Role.SIDE, three)).get()
				.extracting(BigDecimal::toPlainString).isEqualTo("0.9");
		assertThat(amount("고등어", IngredientUnit.EA, Role.REQUIRED, new Serving(MealPurpose.HIGH_PROTEIN, 3, false)))
				.get().extracting(BigDecimal::toPlainString).isEqualTo("2.25");
	}

	@Test
	void 카테고리를_주면_그_값을_쓰고_null이면_사전_카테고리를_쓴다() {
		assertThat(portions.amount("양파", null, IngredientUnit.EA, Role.REQUIRED, BALANCED_1)).get()
				.satisfies(value -> assertThat(value).isEqualByComparingTo("0.3"));
		assertThat(portions.amount("양파", IngredientCategoryCode.MEAT, IngredientUnit.EA, Role.REQUIRED, BALANCED_1))
				.get().satisfies(value -> assertThat(value).isEqualByComparingTo("1"));
		assertThat(portions.amount("우리집 소스", IngredientCategoryCode.SEASONING, IngredientUnit.ML, Role.SIDE,
				BALANCED_1)).get().satisfies(value -> assertThat(value).isEqualByComparingTo("10"));
	}

	@Test
	void 목적이_없거나_인원이_1명보다_적으면_만들_수_없다() {
		assertThatThrownBy(() -> new Serving(null, 1, false)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Serving(MealPurpose.BALANCED, 0, false))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
