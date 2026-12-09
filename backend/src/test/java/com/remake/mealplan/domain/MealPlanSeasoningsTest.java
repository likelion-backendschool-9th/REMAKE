package com.remake.mealplan.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.mealplan.domain.MealPlanSeasonings.Applied;
import com.remake.recipe.domain.RecipeUnit;
import com.remake.user.domain.AllergenCode;

class MealPlanSeasoningsTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 3, 4);
	/** 기본 양념은 사전에서 양념(SEASONING)이다(포함으로 맞출 때 카테고리를 본다, #707 A2). */
	private static final Map<String, IngredientCategoryCode> SEASONING_CATALOG = Map.of("소금",
			IngredientCategoryCode.SEASONING, "설탕", IngredientCategoryCode.SEASONING, "간장",
			IngredientCategoryCode.SEASONING, "고추장", IngredientCategoryCode.SEASONING, "참기름",
			IngredientCategoryCode.SEASONING, "식용유", IngredientCategoryCode.SEASONING);
	private static final MealPlanSeasonings SEASONINGS = new MealPlanSeasonings(new MealPlanIngredientNames(
			new MealPlanCombinationRules(SEASONING_CATALOG, Map.of(), Map.of(), Map.of(), Set.of())));
	private static final AllergenIngredients NONE = AllergenIngredients.of(List.of());
	private static final AllergenIngredients SOY = AllergenIngredients.of(List.of(AllergenCode.SOYBEAN));

	private static FridgeStock stock(long id, String name, String amount, IngredientUnit unit, int expiresInDays,
			BigDecimal gramsPerMl) {
		return new FridgeStock(id, name, new BigDecimal(amount), unit, TODAY.plusDays(expiresInDays),
				IngredientCategoryCode.SEASONING, gramsPerMl);
	}

	private static SlotIngredient ai(String name, String amount, RecipeUnit unit) {
		return new SlotIngredient(null, name, amount == null ? null : new BigDecimal(amount), unit);
	}

	private static SlotIngredient line(Applied applied, String name) {
		return applied.ingredients().stream().filter(i -> i.name().equals(name)).findFirst().orElseThrow();
	}

	private static final SlotIngredient PORK = new SlotIngredient(1L, "돼지고기", new BigDecimal("100"), RecipeUnit.G,
			IngredientCategoryCode.MEAT);
	private static final SlotIngredient SOY_TO_TASTE = new SlotIngredient(null, "간장", null, RecipeUnit.TO_TASTE,
			IngredientCategoryCode.SEASONING);

	@Test
	void AI_양념은_같은_양념_약간_줄을_바꾸고_단위를_바꿀_수_있으면_냉장고에_붙여_뺀다() {
		StockLedger ledger = StockLedger.of(List.of(stock(5L, "진간장", "500", IngredientUnit.ML, 90, null)), List.of(),
				TODAY);

		Applied applied = SEASONINGS.apply(TODAY, List.of(PORK, SOY_TO_TASTE), List.of(ai("간장", "2", RecipeUnit.TBSP)),
				ledger, NONE);

		assertThat(applied.ingredients()).hasSize(2);
		assertThat(line(applied, "간장")).satisfies(i -> {
			assertThat(i.fridgeIngredientId()).isEqualTo(5L);
			assertThat(i.amount()).isEqualByComparingTo("2");
			assertThat(i.unit()).isEqualTo(RecipeUnit.TBSP);
			assertThat(i.categoryCode()).isEqualTo(IngredientCategoryCode.SEASONING);
		});
		assertThat(applied.ledger().available()).singleElement()
				.satisfies(s -> assertThat(s.amount()).isEqualByComparingTo("470"));
	}

	@Test
	void 단위를_바꿀_수_없거나_모자라거나_냉장고에_없는_양념은_붙이지_않아_장바구니에_담긴다() {
		// 소금 g인데 g/ml이 없음(U1), 설탕 10g뿐인데 2큰술(g/ml 0.85 → 25.5g), 고추장은 냉장고에 없음
		StockLedger ledger = StockLedger.of(List.of(stock(1L, "소금", "500", IngredientUnit.G, 90, null),
				stock(2L, "설탕", "10", IngredientUnit.G, 90, new BigDecimal("0.85"))), List.of(), TODAY);

		Applied applied = SEASONINGS.apply(TODAY, List.of(PORK), List.of(ai("소금", "0.5", RecipeUnit.TSP),
				ai("설탕", "2", RecipeUnit.TBSP), ai("고추장", "1", RecipeUnit.TBSP)), ledger, NONE);

		assertThat(applied.ingredients()).filteredOn(SlotIngredient::isShortage).extracting(SlotIngredient::name)
				.containsExactly("소금", "설탕", "고추장");
		assertThat(applied.ledger().available()).extracting(FridgeStock::amount)
				.usingElementComparator(BigDecimal::compareTo).containsExactly(new BigDecimal("500"), BigDecimal.TEN);
	}

	@Test
	void 꼬집_약간은_기한만_보고_붙이고_기본_양념이_아니거나_겹친_양념은_버린다() {
		StockLedger ledger = StockLedger.of(List.of(stock(1L, "꽃소금", "500", IngredientUnit.G, 90, null)), List.of(),
				TODAY);

		Applied applied = SEASONINGS.apply(TODAY, List.of(PORK, SOY_TO_TASTE), List.of(ai("소금", null, RecipeUnit.PINCH),
				ai("굴소스", "1", RecipeUnit.TBSP), ai("소금", "1", RecipeUnit.TSP)), ledger, NONE);

		assertThat(applied.ingredients()).extracting(SlotIngredient::name).containsExactly("돼지고기", "간장", "소금");
		assertThat(line(applied, "소금")).satisfies(i -> {
			assertThat(i.fridgeIngredientId()).isEqualTo(1L);
			assertThat(i.unit()).isEqualTo(RecipeUnit.PINCH);
		});
		// AI가 쓰지 않은 간장 "약간" 줄은 그대로 둔다
		assertThat(line(applied, "간장").unit()).isEqualTo(RecipeUnit.TO_TASTE);
	}

	@Test
	void 냉장고에_있는_기본_양념을_정한_순서대로_알려_준다() {
		List<FridgeStock> stocks = List.of(stock(1L, "참기름", "100", IngredientUnit.ML, 90, null),
				stock(2L, "국간장", "100", IngredientUnit.ML, 90, null),
				stock(3L, "굴소스", "100", IngredientUnit.G, 90, null));

		assertThat(SEASONINGS.pantry(stocks, NONE)).containsExactly("간장", "참기름");
	}

	@Test
	void 고추장은_냉장고_초고추장에_붙지_않고_pantry에도_들지_않는다() {
		// 같은 양념 카테고리여도 막는 짝(#707 A2)
		StockLedger ledger = StockLedger.of(List.of(stock(1L, "초고추장", "300", IngredientUnit.G, 90,
				new BigDecimal("1.25"))), List.of(), TODAY);

		Applied applied = SEASONINGS.apply(TODAY, List.of(PORK), List.of(ai("고추장", "1", RecipeUnit.TBSP)), ledger,
				NONE);

		assertThat(line(applied, "고추장").usesFridge()).isFalse();
		assertThat(SEASONINGS.pantry(List.of(stock(1L, "초고추장", "300", IngredientUnit.G, 90, null)), NONE)).isEmpty();
	}

	@Test
	void 이름이_제외_재료에_걸리는_냉장고_줄에는_양념을_잇지_않고_pantry로도_세지_않는다() {
		// 대두 알레르기: 냉장고에 대두식용유만 있으면 AI 식용유는 잇지 않아 장바구니로 가고, pantry에도 식용유가 없다(#707 B2)
		FridgeStock soyOil = stock(1L, "대두식용유", "900", IngredientUnit.ML, 90, null);
		StockLedger onlySoyOil = StockLedger.of(List.of(soyOil), List.of(), TODAY);

		Applied applied = SEASONINGS.apply(TODAY, List.of(PORK), List.of(ai("식용유", "1", RecipeUnit.TBSP)), onlySoyOil,
				SOY);

		assertThat(line(applied, "식용유")).satisfies(i -> {
			assertThat(i.usesFridge()).isFalse();
			assertThat(i.isShortage()).isTrue();
		});
		assertThat(applied.ledger().available()).singleElement()
				.satisfies(s -> assertThat(s.amount()).isEqualByComparingTo("900"));
		assertThat(SEASONINGS.pantry(List.of(soyOil), SOY)).isEmpty();
		// 알레르기가 없으면 지금처럼 대두식용유에 잇는다
		assertThat(line(SEASONINGS.apply(TODAY, List.of(PORK), List.of(ai("식용유", "1", RecipeUnit.TBSP)), onlySoyOil,
				NONE), "식용유").fridgeIngredientId()).isEqualTo(1L);
		assertThat(SEASONINGS.pantry(List.of(soyOil), NONE)).containsExactly("식용유");

		// 걸리지 않는 식용유 줄도 있으면 그쪽에 잇는다
		FridgeStock oil = stock(2L, "식용유", "500", IngredientUnit.ML, 120, null);
		Applied withOil = SEASONINGS.apply(TODAY, List.of(PORK), List.of(ai("식용유", "1", RecipeUnit.TBSP)),
				StockLedger.of(List.of(soyOil, oil), List.of(), TODAY), SOY);
		assertThat(line(withOil, "식용유").fridgeIngredientId()).isEqualTo(2L);
		assertThat(SEASONINGS.pantry(List.of(soyOil, oil), SOY)).containsExactly("식용유");
		// 양념 이름 자체가 걸리면(대두 → 간장) 냉장고에 있어도 pantry에 넣지 않는다
		assertThat(SEASONINGS.pantry(List.of(stock(3L, "간장", "500", IngredientUnit.ML, 90, null)), SOY)).isEmpty();
	}
}
