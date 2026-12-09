package com.remake.mealplan.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.recipe.domain.RecipeUnit;

class StockLedgerTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 3, 4);

	@Test
	void 남은_양_목록은_배정한_양을_빼고_카테고리를_그대로_둔다() {
		FridgeStock pork = new FridgeStock(1L, "돼지고기 앞다리", new BigDecimal("600"), IngredientUnit.G,
				TODAY.plusDays(4), IngredientCategoryCode.MEAT);
		AllocatedSlot used = new AllocatedSlot(TODAY,
				List.of(new SlotIngredient(1L, "돼지고기 앞다리", new BigDecimal("200"), RecipeUnit.G)));

		List<FridgeStock> available = StockLedger.of(List.of(pork), List.of(used), TODAY).available();

		assertThat(available).singleElement().satisfies(stock -> {
			assertThat(stock.amount()).isEqualByComparingTo("400");
			// 식약처 후보가 "돼지고기 앞다리"를 사전 이름 "돼지고기"에 맞추려면 카테고리가 필요하다(#145 규칙)
			assertThat(stock.categoryCode()).isEqualTo(IngredientCategoryCode.MEAT);
		});
	}

	private static FridgeStock stock(long id, String name, String amount, IngredientUnit unit, int expiresInDays,
			IngredientCategoryCode category) {
		return new FridgeStock(id, name, new BigDecimal(amount), unit, TODAY.plusDays(expiresInDays), category);
	}

	private static SlotIngredient line(long id, String name, String amount, RecipeUnit unit) {
		return new SlotIngredient(id, name, amount == null ? null : new BigDecimal(amount), unit);
	}

	@Test
	void 칸_하나_배정은_남은_양_안이면_빼고_새_장부를_돌려준다() {
		StockLedger ledger = StockLedger.of(List.of(stock(1L, "돼지고기", "300", IngredientUnit.G, 3,
				IngredientCategoryCode.MEAT)), List.of(), TODAY);

		StockLedger next = ledger.reserveSlot(TODAY, List.of(line(1L, "돼지고기", "200", RecipeUnit.G))).orElseThrow();

		assertThat(next.available()).singleElement().satisfies(s -> assertThat(s.amount()).isEqualByComparingTo("100"));
		assertThat(ledger.available()).singleElement().satisfies(s -> assertThat(s.amount()).isEqualByComparingTo("300"));
		assertThat(next.reserveSlot(TODAY, List.of(line(1L, "돼지고기", "200", RecipeUnit.G)))).isEmpty();
	}

	@Test
	void 칸_하나_배정은_단위를_바꿀_수_없으면_양념이라도_배정하지_않는다() {
		// 소금 g인데 g/ml이 없어 작은술을 바꿀 수 없다: 구조1(E4)처럼 양을 무시하지 않고 막는다(U1, 장바구니로)
		StockLedger ledger = StockLedger.of(List.of(stock(1L, "소금", "500", IngredientUnit.G, 30,
				IngredientCategoryCode.SEASONING), stock(2L, "두부", "1", IngredientUnit.EA, 3,
						IngredientCategoryCode.BEAN_TOFU)), List.of(), TODAY);

		assertThat(ledger.reserveSlot(TODAY, List.of(line(1L, "소금", "1", RecipeUnit.TSP)))).isEmpty();
		assertThat(ledger.reserveSlot(TODAY, List.of(line(2L, "두부", "100", RecipeUnit.G)))).isEmpty();
	}

	@Test
	void 칸_하나_배정은_약간이면_기한만_보고_기한이_지나면_막는다() {
		StockLedger ledger = StockLedger.of(List.of(stock(1L, "굴소스", "0", IngredientUnit.G, 1,
				IngredientCategoryCode.SEASONING)), List.of(), TODAY);
		SlotIngredient toTaste = line(1L, "굴소스", null, RecipeUnit.TO_TASTE);

		assertThat(ledger.reserveSlot(TODAY.plusDays(1), List.of(toTaste))).isPresent();
		assertThat(ledger.reserveSlot(TODAY.plusDays(2), List.of(toTaste))).isEmpty();
	}

	@Test
	void 칸_하나_배정은_냉장고와_이어지지_않은_줄을_보지_않고_장부에_없는_id는_막는다() {
		StockLedger ledger = StockLedger.of(List.of(), List.of(), TODAY);

		assertThat(ledger.reserveSlot(TODAY,
				List.of(new SlotIngredient(null, "양파", new BigDecimal("1"), RecipeUnit.EA)))).isPresent();
		assertThat(ledger.reserveSlot(TODAY, List.of(line(9L, "양파", "1", RecipeUnit.EA)))).isEmpty();
	}

	@Test
	void 칸_날짜에_쓸_수_있는_재료는_기한이_빠른_순이고_남은_양이_없거나_기한이_지나면_뺀다() {
		StockLedger ledger = StockLedger.of(List.of(stock(1L, "양파", "2", IngredientUnit.EA, 5, null),
				stock(2L, "대파", "1", IngredientUnit.BUNCH, 1, null), stock(3L, "당근", "0", IngredientUnit.EA, 5, null),
				stock(4L, "애호박", "1", IngredientUnit.EA, 2, null)), List.of(), TODAY);

		assertThat(ledger.usableOn(TODAY.plusDays(2))).extracting(FridgeStock::ingredientId).containsExactly(4L, 1L);
	}
}
