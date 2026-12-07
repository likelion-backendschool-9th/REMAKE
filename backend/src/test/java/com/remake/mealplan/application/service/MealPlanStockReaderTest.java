package com.remake.mealplan.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.mealplan.application.port.out.GeneratedMealSlot;
import com.remake.mealplan.domain.FridgeStock;
import com.remake.mealplan.domain.MealType;
import com.remake.mealplan.domain.SlotIngredient;
import com.remake.recipe.domain.RecipeUnit;

// 이름으로 냉장고 재료 다시 연결하기(#91)의 단위 기준: Spring 없이 확인한다.
class MealPlanStockReaderTest {

	private static final LocalDate DAY = LocalDate.of(2026, 12, 8);
	private static final long GARLIC = 7L;

	private static GeneratedMealSlot slotUsing(SlotIngredient ingredient) {
		return new GeneratedMealSlot(DAY, MealType.DINNER, "마늘 볶음", 10, null, List.of(ingredient), List.of("볶는다."));
	}

	private static FridgeStock garlic() {
		return new FridgeStock(GARLIC, "다진마늘", new BigDecimal("200"), IngredientUnit.G, DAY.plusDays(5),
				IngredientCategoryCode.VEGETABLE);
	}

	@Test
	void g_ml이_있으면_큰술로_쓴_줄도_g인_냉장고_재료로_다시_연결한다() {
		// #610: AI가 냉장고 id 없이 "다진마늘 1큰술"을 쓰면, 냉장고 다진마늘(g)에 g/ml이 있을 때만 연결한다
		SlotIngredient written = new SlotIngredient(null, "다진마늘", BigDecimal.ONE, RecipeUnit.TBSP);

		GeneratedMealSlot linked = MealPlanStockReader.relinkFridgeByName(slotUsing(written),
				List.of(garlic().withGramsPerMl(new BigDecimal("0.8"))));
		GeneratedMealSlot notLinked = MealPlanStockReader.relinkFridgeByName(slotUsing(written), List.of(garlic()));

		assertThat(linked.ingredients()).singleElement()
				.satisfies(ingredient -> assertThat(ingredient.fridgeIngredientId()).isEqualTo(GARLIC));
		assertThat(notLinked.ingredients()).singleElement()
				.satisfies(ingredient -> assertThat(ingredient.usesFridge()).isFalse());
	}

	private static final long ZUCCHINI = 8L;
	private static final long GREEN_ONION = 9L;
	private static final long CABBAGE = 10L;
	private static final long TOFU = 11L;
	private static final long SHIITAKE = 12L;

	private static List<FridgeStock> fridge() {
		return List.of(
				new FridgeStock(ZUCCHINI, "애호박", new BigDecimal("3"), IngredientUnit.EA, DAY.plusDays(5),
						IngredientCategoryCode.VEGETABLE),
				new FridgeStock(GREEN_ONION, "대파", new BigDecimal("2"), IngredientUnit.BUNCH, DAY.plusDays(5),
						IngredientCategoryCode.VEGETABLE),
				new FridgeStock(CABBAGE, "양배추", BigDecimal.ONE, IngredientUnit.EA, DAY.plusDays(5),
						IngredientCategoryCode.VEGETABLE),
				new FridgeStock(TOFU, "두부", new BigDecimal("1.3"), IngredientUnit.EA, DAY.plusDays(5),
						IngredientCategoryCode.BEAN_TOFU));
	}

	private static SlotIngredient only(GeneratedMealSlot slot) {
		assertThat(slot.ingredients()).hasSize(1);
		return slot.ingredients().getFirst();
	}

	@Test
	void 냉장고와_다른_단_단위로_쓴_줄은_한_끼_양에_가까우면_냉장고_단위로_읽는다() {
		// 12-07 실측: 냉장고 애호박 EA인데 "애호박 0.6BUNCH"(2인분 곁재료 한 끼 0.6개)로 써서 장부가 통째로 쓴 것으로 봤다
		SlotIngredient written = new SlotIngredient(ZUCCHINI, "애호박", new BigDecimal("0.6"), RecipeUnit.BUNCH);

		SlotIngredient matched = only(MealPlanStockReader.normalizeFridgeLinks(slotUsing(written), fridge(), 2));

		assertThat(matched.unit()).isEqualTo(RecipeUnit.EA);
		assertThat(matched.amount()).isEqualByComparingTo("0.6");
		assertThat(matched.fridgeIngredientId()).isEqualTo(ZUCCHINI);
	}

	@Test
	void 단이_아닌_다른_개수_단위끼리는_숫자가_그_단위일_수_있어_바꾸지_않는다() {
		// PR #665 리뷰: 냉장고 표고버섯 1팩, 4인분에 "표고버섯 2개"를 2팩으로 읽어 남은 1팩보다 많아져 잘렸다.
		// 1팩에 몇 개인지 알 수 없으므로 바꾸지 않고 지금처럼 통째로 쓴 것으로 본다
		List<FridgeStock> fridge = List.of(new FridgeStock(SHIITAKE, "표고버섯", BigDecimal.ONE, IngredientUnit.PACK,
				DAY.plusDays(5), IngredientCategoryCode.VEGETABLE));
		SlotIngredient pieces = new SlotIngredient(SHIITAKE, "표고버섯", new BigDecimal("2"), RecipeUnit.EA);
		// 두부 EA에 "두부 0.6PACK"도 같다(개수 단위끼리지만 단이 아님)
		SlotIngredient tofu = new SlotIngredient(TOFU, "두부", new BigDecimal("0.6"), RecipeUnit.PACK);

		SlotIngredient kept = only(MealPlanStockReader.normalizeFridgeLinks(slotUsing(pieces), fridge, 4));
		SlotIngredient keptTofu = only(MealPlanStockReader.normalizeFridgeLinks(slotUsing(tofu), fridge(), 2));

		assertThat(kept.unit()).isEqualTo(RecipeUnit.EA);
		assertThat(kept.amount()).isEqualByComparingTo("2");
		assertThat(keptTofu.unit()).isEqualTo(RecipeUnit.PACK);
	}

	@Test
	void 한_끼_양과_크게_다르거나_무게로_쓴_줄은_단위를_바꾸지_않는다() {
		// "대파 1EA"(한 대)는 냉장고 단위로 읽으면 1단이라 2인분 곁재료 한 끼 0.2단의 2배를 넘는다 → 그대로(지금처럼 통째로 씀)
		SlotIngredient stalk = new SlotIngredient(GREEN_ONION, "대파", BigDecimal.ONE, RecipeUnit.EA);
		// 무게↔개수는 개수 단위끼리가 아니라 그대로
		SlotIngredient grams = new SlotIngredient(CABBAGE, "양배추", new BigDecimal("100"), RecipeUnit.G);
		// 냉장고에 없는 재료(사야 할 재료)는 상관없다
		SlotIngredient bought = new SlotIngredient(null, "부추", new BigDecimal("0.2"), RecipeUnit.BUNCH);

		assertThat(only(MealPlanStockReader.normalizeFridgeLinks(slotUsing(stalk), fridge(), 2)).unit())
				.isEqualTo(RecipeUnit.EA);
		assertThat(only(MealPlanStockReader.normalizeFridgeLinks(slotUsing(grams), fridge(), 2)).unit())
				.isEqualTo(RecipeUnit.G);
		assertThat(only(MealPlanStockReader.normalizeFridgeLinks(slotUsing(bought), fridge(), 2)).unit())
				.isEqualTo(RecipeUnit.BUNCH);
	}
}
