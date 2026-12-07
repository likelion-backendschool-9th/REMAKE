package com.remake.mealplan.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.recipe.domain.RecipeUnit;

// 도메인 규칙: Spring 없이 확인한다.
class MealPlanTrimmerTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 11, 25);
	private static final LocalDate FAR = TODAY.plusMonths(1);
	private static final long PORK = 1L;
	private static final long ONION = 2L;
	private static final long SOY = 3L;

	private static FridgeStock stock(long id, String amount, IngredientUnit unit) {
		return new FridgeStock(id, "재료" + id, new BigDecimal(amount), unit, FAR);
	}

	private static SlotIngredient fridge(long id, String amount, RecipeUnit unit) {
		return new SlotIngredient(id, "재료" + id, amount == null ? null : new BigDecimal(amount), unit);
	}

	private static SlotIngredient missing(String name, String amount, RecipeUnit unit) {
		return new SlotIngredient(null, name, amount == null ? null : new BigDecimal(amount), unit);
	}

	private static PlannedSlot slot(int day, MealType mealType, SlotIngredient... ingredients) {
		return new PlannedSlot(TODAY.plusDays(day - 1L), mealType, List.of(ingredients));
	}

	private static MealSchedule schedule(int days, Set<MealType> mealTypes) {
		return new MealSchedule(TODAY, days, mealTypes, Set.of());
	}

	private static StockLedger ledger(List<FridgeStock> stocks) {
		return StockLedger.of(stocks, List.of(), TODAY);
	}

	/** days일 동안 매 끼니 돼지고기 need g를 쓰는 칸들. */
	private static List<PlannedSlot> porkEveryMeal(int days, Set<MealType> mealTypes, String need) {
		List<PlannedSlot> slots = new ArrayList<>();
		for (int day = 1; day <= days; day++) {
			for (MealType mealType : mealTypes) {
				slots.add(slot(day, mealType, fridge(PORK, need, RecipeUnit.G)));
			}
		}
		return slots;
	}

	@Test
	void 재료가_넉넉하면_모든_날을_만든다() {
		Set<MealType> meals = EnumSet.of(MealType.LUNCH, MealType.DINNER);

		TrimResult result = MealPlanTrimmer.trim(schedule(3, meals), porkEveryMeal(3, meals, "100"),
				ledger(List.of(stock(PORK, "600", IngredientUnit.G))));

		assertThat(result.generatedDays()).isEqualTo(3);
		assertThat(result.hasNoDays()).isFalse();
		assertThat(result.stop()).isEqualTo(TrimResult.Stop.COMPLETE);
		assertThat(result.stoppedByStock()).isFalse();
	}

	@Test
	void 한_끼라도_모자란_날부터_그날_전체를_버리고_멈춘다() {
		Set<MealType> meals = EnumSet.allOf(MealType.class);

		// 하루 300g씩, 냉장고 800g: 3일째 점심(누적 800g)까지는 되지만 저녁에서 모자란다.
		TrimResult result = MealPlanTrimmer.trim(schedule(5, meals), porkEveryMeal(5, meals, "100"),
				ledger(List.of(stock(PORK, "800", IngredientUnit.G))));

		assertThat(result.generatedDays()).isEqualTo(2);
		assertThat(result.stop()).isEqualTo(TrimResult.Stop.OUT_OF_STOCK);
		assertThat(result.stoppedByStock()).isTrue();
		// 로그용 설명: 처음 막힌 칸과 재료(이름 대신 냉장고 id), 그날 앞 끼니를 뺀 남은 양
		assertThat(result.stopDetail()).isEqualTo("2026-11-27 DINNER 남은 양 부족 fridgeId=1 필요=100G 남음=0G");
	}

	@Test
	void 양념은_단위를_바꿀_수_없어도_남은_양으로_자르지_않는다() {
		// 12-04 E4: 냉장고 설탕은 g인데 작은술로 쓰면 통째로 쓴 것으로 처리돼 다음 칸에서 "남은 양 0"으로 잘렸다
		Set<MealType> meals = EnumSet.of(MealType.DINNER);
		FridgeStock sugar = new FridgeStock(SOY, "설탕", new BigDecimal("10"), IngredientUnit.G, FAR,
				IngredientCategoryCode.SEASONING);
		List<PlannedSlot> slots = new ArrayList<>();
		for (int day = 1; day <= 3; day++) {
			slots.add(slot(day, MealType.DINNER, fridge(PORK, "100", RecipeUnit.G), fridge(SOY, "1", RecipeUnit.TSP)));
		}

		TrimResult result = MealPlanTrimmer.trim(schedule(3, meals), slots,
				ledger(List.of(stock(PORK, "1000", IngredientUnit.G), sugar)));

		assertThat(result.generatedDays()).isEqualTo(3);
		assertThat(result.stop()).isEqualTo(TrimResult.Stop.COMPLETE);
	}

	@Test
	void 단위를_바꿀_수_있는_양념은_다른_재료처럼_남은_양으로_자른다() {
		// PR #580 리뷰: 고추장 30G를 끼니마다 10G씩 쓰면 3일째까지만 된다(요리 완료 차감과 맞춤, #78·#158)
		Set<MealType> meals = EnumSet.of(MealType.DINNER);
		FridgeStock gochujang = new FridgeStock(SOY, "고추장", new BigDecimal("30"), IngredientUnit.G, FAR,
				IngredientCategoryCode.SEASONING);
		List<PlannedSlot> slots = new ArrayList<>();
		for (int day = 1; day <= 5; day++) {
			slots.add(slot(day, MealType.DINNER, fridge(PORK, "100", RecipeUnit.G), fridge(SOY, "10", RecipeUnit.G)));
		}

		TrimResult result = MealPlanTrimmer.trim(schedule(5, meals), slots,
				ledger(List.of(stock(PORK, "1000", IngredientUnit.G), gochujang)));

		assertThat(result.generatedDays()).isEqualTo(3);
		assertThat(result.stop()).isEqualTo(TrimResult.Stop.OUT_OF_STOCK);
	}

	@Test
	void g_ml이_있는_재료는_큰술을_g으로_바꿔_남은_양에서_뺀다() {
		// #610: 냉장고 다진마늘 30g(채소, g/ml 0.8), 끼니마다 1큰술 = 15ml × 0.8 = 12g → 2일(24g)까지 냉장고에서 쓰고, 3일째는 6g만 남는다.
		// g/ml이 없으면 첫 끼가 다진마늘을 통째로 쓴 것으로 본다. 채소는 모자라도 자르지 않고 사야 할 재료로 바뀐다(D5)
		Set<MealType> meals = EnumSet.of(MealType.DINNER);
		FridgeStock garlic = new FridgeStock(ONION, "다진마늘", new BigDecimal("30"), IngredientUnit.G, FAR,
				IngredientCategoryCode.VEGETABLE);
		List<PlannedSlot> slots = new ArrayList<>();
		for (int day = 1; day <= 3; day++) {
			slots.add(slot(day, MealType.DINNER, fridge(PORK, "100", RecipeUnit.G), fridge(ONION, "1", RecipeUnit.TBSP)));
		}

		TrimResult withGramsPerMl = MealPlanTrimmer.trim(schedule(3, meals), slots,
				ledger(List.of(stock(PORK, "1000", IngredientUnit.G), garlic.withGramsPerMl(new BigDecimal("0.8")))));
		TrimResult without = MealPlanTrimmer.trim(schedule(3, meals), slots,
				ledger(List.of(stock(PORK, "1000", IngredientUnit.G), garlic)));

		assertThat(withGramsPerMl.generatedDays()).isEqualTo(3);
		assertThat(garlicFromFridge(withGramsPerMl)).containsExactly(true, true, false);
		assertThat(without.generatedDays()).isEqualTo(3);
		assertThat(garlicFromFridge(without)).containsExactly(true, false, false);
		assertThat(without.shortages()).extracting(shortage -> shortage.ingredient().name())
				.containsExactly("재료" + ONION, "재료" + ONION);
	}

	/** 날마다 다진마늘 줄(칸의 두 번째 줄)이 냉장고에서 나왔는지(false면 사야 할 재료로 바뀜). */
	private static List<Boolean> garlicFromFridge(TrimResult result) {
		return result.slots().stream().map(slot -> slot.ingredients().get(1).usesFridge()).toList();
	}

	@Test
	void 채소가_모자라거나_기한이_지나면_그날을_자르지_않고_사야_할_재료로_바꾸고_고기는_그대로_자른다() {
		// D5: 냉장고 대파 0.4단(2일째 기한), 끼니마다 0.2단. 3일째는 기한이 지나 사야 할 재료로, 고기 250g은 3일째에 모자라 자른다
		Set<MealType> meals = EnumSet.of(MealType.DINNER);
		FridgeStock greenOnion = new FridgeStock(ONION, "우리집 대파", new BigDecimal("0.4"), IngredientUnit.BUNCH,
				TODAY.plusDays(1), IngredientCategoryCode.VEGETABLE);
		List<PlannedSlot> slots = new ArrayList<>();
		for (int day = 1; day <= 3; day++) {
			slots.add(slot(day, MealType.DINNER, fridge(PORK, "100", RecipeUnit.G),
					new SlotIngredient(ONION, "우리집 대파", new BigDecimal("0.2"), RecipeUnit.BUNCH)));
		}

		TrimResult enoughMeat = MealPlanTrimmer.trim(schedule(3, meals), slots,
				ledger(List.of(stock(PORK, "1000", IngredientUnit.G), greenOnion)));
		TrimResult shortMeat = MealPlanTrimmer.trim(schedule(3, meals), slots,
				ledger(List.of(stock(PORK, "250", IngredientUnit.G), greenOnion)));

		assertThat(enoughMeat.generatedDays()).isEqualTo(3);
		SlotIngredient bought = enoughMeat.slots().get(2).ingredients().get(1);
		assertThat(bought.usesFridge()).isFalse();
		assertThat(bought.categoryCode()).isEqualTo(IngredientCategoryCode.VEGETABLE);
		assertThat(enoughMeat.shortages()).extracting(shortage -> shortage.ingredient().name()).containsExactly("우리집 대파");
		assertThat(shortMeat.generatedDays()).isEqualTo(2);
		assertThat(shortMeat.stop()).isEqualTo(TrimResult.Stop.OUT_OF_STOCK);
	}

	@Test
	void 냉장고_쌀이_KG이고_레시피가_컵이면_g_ml로_바꿔_한_끼분만_뺀다() {
		// V51(12-07): 사전의 쌀은 KG, 레시피는 "쌀 1컵". g/ml 0.8이면 1컵 = 200ml × 0.8 = 160g이라 쌀 10KG로 3일 모두 된다.
		// g/ml이 없으면 첫 밥요리가 쌀 전체를 쓴 것으로 봐서 두 번째 밥요리에서 잘렸다(12-07 로컬 실측).
		Set<MealType> meals = EnumSet.of(MealType.LUNCH);
		FridgeStock rice = new FridgeStock(ONION, "쌀", BigDecimal.TEN, IngredientUnit.KG, FAR,
				IngredientCategoryCode.GRAIN);
		List<PlannedSlot> slots = new ArrayList<>();
		for (int day = 1; day <= 3; day++) {
			slots.add(slot(day, MealType.LUNCH, fridge(PORK, "100", RecipeUnit.G), fridge(ONION, "1", RecipeUnit.CUP)));
		}

		TrimResult withGramsPerMl = MealPlanTrimmer.trim(schedule(3, meals), slots,
				ledger(List.of(stock(PORK, "1000", IngredientUnit.G), rice.withGramsPerMl(new BigDecimal("0.8")))));
		TrimResult without = MealPlanTrimmer.trim(schedule(3, meals), slots,
				ledger(List.of(stock(PORK, "1000", IngredientUnit.G), rice)));

		assertThat(withGramsPerMl.generatedDays()).isEqualTo(3);
		assertThat(withGramsPerMl.stop()).isEqualTo(TrimResult.Stop.COMPLETE);
		assertThat(without.generatedDays()).isEqualTo(1);
	}

	@Test
	void g_ml이_있는_양념은_큰술을_g으로_바꿔_남은_양으로_자른다() {
		// #610: 냉장고 고춧가루 40g(양념, g/ml 0.5), 끼니마다 2큰술 = 30ml × 0.5 = 15g → 2일까지.
		// g/ml이 없으면 바꿀 수 없는 양념이라 양을 세지 않고 3일 모두 만든다(12-04 E4).
		Set<MealType> meals = EnumSet.of(MealType.DINNER);
		FridgeStock pepper = new FridgeStock(SOY, "고춧가루", new BigDecimal("40"), IngredientUnit.G, FAR,
				IngredientCategoryCode.SEASONING);
		List<PlannedSlot> slots = new ArrayList<>();
		for (int day = 1; day <= 3; day++) {
			slots.add(slot(day, MealType.DINNER, fridge(PORK, "100", RecipeUnit.G), fridge(SOY, "2", RecipeUnit.TBSP)));
		}

		TrimResult withGramsPerMl = MealPlanTrimmer.trim(schedule(3, meals), slots,
				ledger(List.of(stock(PORK, "1000", IngredientUnit.G), pepper.withGramsPerMl(new BigDecimal("0.5")))));
		TrimResult without = MealPlanTrimmer.trim(schedule(3, meals), slots,
				ledger(List.of(stock(PORK, "1000", IngredientUnit.G), pepper)));

		assertThat(withGramsPerMl.generatedDays()).isEqualTo(2);
		assertThat(without.generatedDays()).isEqualTo(3);
	}

	@Test
	void g_ml이_있으면_남은_양을_돌려줄_때도_g_ml을_그대로_둔다() {
		// AI에 보낼 남은 양 목록을 다시 만들 때 g/ml이 빠지면 교체·재시도에서 다시 통째로 쓴 것으로 계산된다
		FridgeStock garlic = new FridgeStock(ONION, "다진마늘", new BigDecimal("30"), IngredientUnit.G, FAR,
				IngredientCategoryCode.VEGETABLE).withGramsPerMl(new BigDecimal("0.8"));
		AllocatedSlot used = new AllocatedSlot(TODAY, List.of(fridge(ONION, "1", RecipeUnit.TBSP)));

		assertThat(StockLedger.of(List.of(garlic), List.of(used), TODAY).available()).singleElement()
				.satisfies(stock -> {
					assertThat(stock.amount()).isEqualByComparingTo("18");
					assertThat(stock.gramsPerMl()).isEqualByComparingTo("0.8");
				});
	}

	@Test
	void 칸이_빠진_날에서_멈추면_AI가_못_만든_것으로_구분한다() {
		Set<MealType> meals = EnumSet.of(MealType.DINNER);
		// 3일째 칸이 없다(AI가 못 만듦으로 보낸 칸은 빠진 칸으로 넘어온다). 재료는 넉넉하다
		List<PlannedSlot> slots = List.of(
				slot(1, MealType.DINNER, fridge(PORK, "100", RecipeUnit.G)),
				slot(2, MealType.DINNER, fridge(PORK, "100", RecipeUnit.G)));

		TrimResult result = MealPlanTrimmer.trim(schedule(3, meals), slots,
				ledger(List.of(stock(PORK, "1000", IngredientUnit.G))));

		assertThat(result.generatedDays()).isEqualTo(2);
		assertThat(result.stop()).isEqualTo(TrimResult.Stop.SKIPPED_BY_AI);
		assertThat(result.stoppedByStock()).isFalse();
		assertThat(result.stopDetail()).isEqualTo("2026-11-27 빠진 끼니 [DINNER]");
	}

	@Test
	void 뒤_날이_되더라도_건너뛰지_않는다() {
		Set<MealType> meals = EnumSet.of(MealType.DINNER);
		List<PlannedSlot> slots = List.of(
				slot(1, MealType.DINNER, fridge(PORK, "100", RecipeUnit.G)),
				slot(2, MealType.DINNER, fridge(PORK, "500", RecipeUnit.G)),
				slot(3, MealType.DINNER, fridge(PORK, "100", RecipeUnit.G)));

		TrimResult result = MealPlanTrimmer.trim(schedule(3, meals), slots,
				ledger(List.of(stock(PORK, "300", IngredientUnit.G))));

		assertThat(result.generatedDays()).isEqualTo(1);
	}

	@Test
	void 첫날부터_못_만들면_0일이다() {
		TrimResult result = MealPlanTrimmer.trim(schedule(2, EnumSet.of(MealType.DINNER)),
				porkEveryMeal(2, EnumSet.of(MealType.DINNER), "500"),
				ledger(List.of(stock(PORK, "300", IngredientUnit.G))));

		assertThat(result.generatedDays()).isZero();
		assertThat(result.hasNoDays()).isTrue();
		assertThat(result.shortages()).isEmpty();
	}

	@Test
	void 냉장고_재료를_하나도_안_쓰는_칸은_만들_수_없다() {
		List<PlannedSlot> slots = List.of(
				slot(1, MealType.DINNER, missing("소고기", "200", RecipeUnit.G)));

		TrimResult result = MealPlanTrimmer.trim(schedule(1, EnumSet.of(MealType.DINNER)), slots,
				ledger(List.of(stock(PORK, "300", IngredientUnit.G))));

		assertThat(result.generatedDays()).isZero();
	}

	@Test
	void 냉장고_재료를_약간이나_꼬집으로만_쓰면_냉장고_재료를_쓴_것으로_보지_않는다() {
		List<PlannedSlot> slots = List.of(
				slot(1, MealType.DINNER, fridge(SOY, null, RecipeUnit.TO_TASTE), fridge(SOY, "1", RecipeUnit.PINCH)));

		TrimResult result = MealPlanTrimmer.trim(schedule(1, EnumSet.of(MealType.DINNER)), slots,
				ledger(List.of(stock(SOY, "500", IngredientUnit.ML))));

		assertThat(result.generatedDays()).isZero();
	}

	@Test
	void 같은_종류_단위는_환산해서_계산한다() {
		Set<MealType> meals = EnumSet.of(MealType.DINNER);
		// 간장 0.1L = 100ml, 하루 3큰술 = 45ml → 2일까지
		List<PlannedSlot> slots = new ArrayList<>();
		for (int day = 1; day <= 3; day++) {
			slots.add(slot(day, MealType.DINNER, fridge(SOY, "3", RecipeUnit.TBSP)));
		}

		TrimResult result = MealPlanTrimmer.trim(schedule(3, meals), slots,
				ledger(List.of(stock(SOY, "0.1", IngredientUnit.L))));

		assertThat(result.generatedDays()).isEqualTo(2);
	}

	@Test
	void 단위_종류가_다르면_그_칸이_재료를_통째로_쓴다() {
		Set<MealType> meals = EnumSet.of(MealType.DINNER);
		// 냉장고 삼겹살 2팩, 레시피 300g: 팩과 g는 바꿀 수 없어 첫 끼가 2팩을 다 쓴다.
		TrimResult result = MealPlanTrimmer.trim(schedule(2, meals), porkEveryMeal(2, meals, "300"),
				ledger(List.of(stock(PORK, "2", IngredientUnit.PACK))));

		assertThat(result.generatedDays()).isEqualTo(1);
	}

	@Test
	void 개수_단위는_같은_단위끼리만_계산한다() {
		Set<MealType> meals = EnumSet.of(MealType.DINNER);
		List<PlannedSlot> sameUnit = List.of(
				slot(1, MealType.DINNER, fridge(ONION, "1", RecipeUnit.EA)),
				slot(2, MealType.DINNER, fridge(ONION, "1", RecipeUnit.EA)));
		List<PlannedSlot> otherUnit = List.of(
				slot(1, MealType.DINNER, fridge(ONION, "1", RecipeUnit.PACK)),
				slot(2, MealType.DINNER, fridge(ONION, "1", RecipeUnit.PACK)));
		List<FridgeStock> onions = List.of(stock(ONION, "2", IngredientUnit.EA));

		assertThat(MealPlanTrimmer.trim(schedule(2, meals), sameUnit, ledger(onions)).generatedDays()).isEqualTo(2);
		assertThat(MealPlanTrimmer.trim(schedule(2, meals), otherUnit, ledger(onions)).generatedDays()).isEqualTo(1);
	}

	@Test
	void 한_칸에서_같은_재료를_여러_줄로_쓰면_합쳐서_확인한다() {
		List<PlannedSlot> slots = List.of(slot(1, MealType.DINNER,
				fridge(PORK, "200", RecipeUnit.G), fridge(PORK, "200", RecipeUnit.G)));

		TrimResult result = MealPlanTrimmer.trim(schedule(1, EnumSet.of(MealType.DINNER)), slots,
				ledger(List.of(stock(PORK, "300", IngredientUnit.G))));

		assertThat(result.generatedDays()).isZero();
	}

	@Test
	void 다른_식단표가_배정한_양은_빼고_계산한다() {
		Set<MealType> meals = EnumSet.of(MealType.DINNER);
		// 다른 식단표(이번 기간 밖)의 칸이 200g을 쓰기로 했다. 냉장고 400g → 남은 200g → 하루 100g씩 2일
		AllocatedSlot other = new AllocatedSlot(TODAY.plusDays(10), List.of(fridge(PORK, "200", RecipeUnit.G)));
		StockLedger ledger = StockLedger.of(List.of(stock(PORK, "400", IngredientUnit.G)), List.of(other), TODAY);

		TrimResult result = MealPlanTrimmer.trim(schedule(3, meals), porkEveryMeal(3, meals, "100"), ledger);

		assertThat(result.generatedDays()).isEqualTo(2);
	}

	@Test
	void AI에_알려_준_양을_다_쓰는_칸들은_모두_만든다() {
		Set<MealType> meals = EnumSet.of(MealType.DINNER);
		// 냉장고 1000g, 남는 칸이 200g을 잡아 둠 → AI에 800g을 알려 준다.
		// 자르기도 같은 장부라 하루 200g씩 4일이면 800g을 다 써도 4일 모두 만든다.
		List<AllocatedSlot> remaining = List.of(
				new AllocatedSlot(TODAY.plusDays(10), List.of(fridge(PORK, "200", RecipeUnit.G))));
		StockLedger ledger = StockLedger.of(List.of(stock(PORK, "1000", IngredientUnit.G)), remaining, TODAY);

		assertThat(ledger.available()).singleElement()
				.satisfies(stock -> assertThat(stock.amount()).isEqualByComparingTo("800"));
		assertThat(MealPlanTrimmer.trim(schedule(4, meals), porkEveryMeal(4, meals, "200"), ledger).generatedDays())
				.isEqualTo(4);
		assertThat(MealPlanTrimmer.trim(schedule(5, meals), porkEveryMeal(5, meals, "200"), ledger).generatedDays())
				.isEqualTo(4);
	}

	@Test
	void 소비기한이_지난_재료는_쓰지_않고_오늘까지인_재료는_쓴다() {
		FridgeStock expired = new FridgeStock(PORK, "돼지고기", new BigDecimal("500"), IngredientUnit.G,
				TODAY.minusDays(1));
		FridgeStock dDay = new FridgeStock(ONION, "양파", new BigDecimal("2"), IngredientUnit.EA, TODAY);
		StockLedger ledger = ledger(List.of(expired, dDay));
		MealSchedule oneDinner = schedule(1, EnumSet.of(MealType.DINNER));

		assertThat(ledger.available()).extracting(FridgeStock::ingredientId).containsExactly(ONION);
		assertThat(MealPlanTrimmer.trim(oneDinner,
				List.of(slot(1, MealType.DINNER, fridge(PORK, "100", RecipeUnit.G))), ledger).generatedDays())
				.isZero();
		assertThat(MealPlanTrimmer.trim(oneDinner,
				List.of(slot(1, MealType.DINNER, fridge(ONION, "1", RecipeUnit.EA))), ledger).generatedDays())
				.isEqualTo(1);
	}

	@Test
	void 칸_날짜_전에_소비기한이_끝나는_재료를_쓴_날부터_멈춘다() {
		Set<MealType> meals = EnumSet.of(MealType.DINNER);
		// 돼지고기는 2일째까지. 1·2일째는 쓰고, 3일째에 쓰면 그날부터 자른다(양은 넉넉하다).
		FridgeStock pork = new FridgeStock(PORK, "돼지고기", new BigDecimal("1000"), IngredientUnit.G,
				TODAY.plusDays(1));
		FridgeStock onion = stock(ONION, "5", IngredientUnit.EA);
		StockLedger ledger = ledger(List.of(pork, onion));

		assertThat(MealPlanTrimmer.trim(schedule(4, meals), porkEveryMeal(4, meals, "100"), ledger).generatedDays())
				.isEqualTo(2);
		// 기한 지난 재료 없이 다른 냉장고 재료만 쓰면 3일째도 만든다
		List<PlannedSlot> switched = List.of(
				slot(1, MealType.DINNER, fridge(PORK, "100", RecipeUnit.G)),
				slot(2, MealType.DINNER, fridge(PORK, "100", RecipeUnit.G)),
				slot(3, MealType.DINNER, fridge(ONION, "1", RecipeUnit.EA)));
		assertThat(MealPlanTrimmer.trim(schedule(3, meals), switched, ledger).generatedDays()).isEqualTo(3);
	}

	@Test
	void 약간으로_곁들인_재료도_칸_날짜_전에_소비기한이_끝나면_그날부터_멈춘다() {
		// 양 없는 줄은 양은 빼지 않지만 기한은 본다. 간장은 오늘까지라 1일째 칸은 되고 2일째 칸에서 멈춘다
		FridgeStock soy = new FridgeStock(SOY, "간장", new BigDecimal("500"), IngredientUnit.ML, TODAY);
		StockLedger ledger = ledger(List.of(soy, stock(PORK, "300", IngredientUnit.G)));
		List<PlannedSlot> slots = List.of(
				slot(1, MealType.DINNER, fridge(PORK, "100", RecipeUnit.G), fridge(SOY, null, RecipeUnit.TO_TASTE)),
				slot(2, MealType.DINNER, fridge(PORK, "100", RecipeUnit.G), fridge(SOY, null, RecipeUnit.TO_TASTE)));

		assertThat(MealPlanTrimmer.trim(schedule(2, EnumSet.of(MealType.DINNER)), slots, ledger).generatedDays())
				.isEqualTo(1);
	}

	@Test
	void 이미_소비기한이_지난_재료를_꼬집으로만_써도_배정하지_않는다() {
		// 어제까지인 간장은 장부에 없다. 꼬집 줄이라도 그 재료를 가리키면 첫날부터 만들지 않는다
		FridgeStock soy = new FridgeStock(SOY, "간장", new BigDecimal("500"), IngredientUnit.ML, TODAY.minusDays(1));
		StockLedger ledger = ledger(List.of(soy, stock(PORK, "300", IngredientUnit.G)));
		List<PlannedSlot> slots = List.of(
				slot(1, MealType.DINNER, fridge(PORK, "100", RecipeUnit.G), fridge(SOY, "1", RecipeUnit.PINCH)));

		assertThat(MealPlanTrimmer.trim(schedule(1, EnumSet.of(MealType.DINNER)), slots, ledger).generatedDays())
				.isZero();
	}

	@Test
	void 장바구니에는_남긴_날의_냉장고에_없는_재료만_담고_약간과_꼬집은_뺀다() {
		Set<MealType> meals = EnumSet.of(MealType.DINNER);
		SlotIngredient greenOnion = missing("대파", "1", RecipeUnit.BUNCH);
		List<PlannedSlot> slots = List.of(
				slot(1, MealType.DINNER, fridge(PORK, "200", RecipeUnit.G), greenOnion,
						missing("소금", null, RecipeUnit.TO_TASTE), missing("후추", "1", RecipeUnit.PINCH)),
				slot(2, MealType.DINNER, fridge(PORK, "200", RecipeUnit.G), missing("마늘", "10", RecipeUnit.G)));

		TrimResult result = MealPlanTrimmer.trim(schedule(2, meals), slots,
				ledger(List.of(stock(PORK, "300", IngredientUnit.G))));

		assertThat(result.generatedDays()).isEqualTo(1);
		assertThat(result.shortages()).containsExactly(
				new TrimResult.Shortage(new MealSlotKey(TODAY, MealType.DINNER), greenOnion));
	}

	@Test
	void 물은_냉장고에_없어도_장바구니에_담지_않고_양념은_담는다() {
		// 레시피 생성(#201)과 같은 기준: 물만 예외, 소금 같은 양념은 양이 있으면 부족 재료다(#158)
		SlotIngredient salt = missing("소금", "1", RecipeUnit.TSP);
		List<PlannedSlot> slots = List.of(slot(1, MealType.DINNER, fridge(PORK, "200", RecipeUnit.G),
				missing("물", "500", RecipeUnit.ML), missing(" 물 ", "100", RecipeUnit.ML), salt));

		TrimResult result = MealPlanTrimmer.trim(schedule(1, EnumSet.of(MealType.DINNER)), slots,
				ledger(List.of(stock(PORK, "300", IngredientUnit.G))));

		assertThat(result.generatedDays()).isEqualTo(1);
		assertThat(result.shortages()).containsExactly(
				new TrimResult.Shortage(new MealSlotKey(TODAY, MealType.DINNER), salt));
	}

	@Test
	void 남기는_칸은_채우지_않고_남기는_칸만_있는_날도_만든_날로_센다() {
		// 오늘 아침·점심은 이미 요리해서 남긴다. 오늘은 저녁만, 내일은 모든 끼니를 채운다.
		Set<MealType> meals = EnumSet.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER);
		Set<MealSlotKey> kept = Set.of(
				new MealSlotKey(TODAY, MealType.BREAKFAST), new MealSlotKey(TODAY, MealType.LUNCH));
		MealSchedule schedule = new MealSchedule(TODAY, 2, meals, kept);
		List<PlannedSlot> slots = new ArrayList<>(List.of(slot(1, MealType.DINNER, fridge(PORK, "100", RecipeUnit.G))));
		for (MealType mealType : meals) {
			slots.add(slot(2, mealType, fridge(PORK, "100", RecipeUnit.G)));
		}

		TrimResult result = MealPlanTrimmer.trim(schedule, slots, ledger(List.of(stock(PORK, "400", IngredientUnit.G))));

		assertThat(schedule.mealTypesOn(TODAY)).containsExactly(MealType.DINNER);
		assertThat(result.generatedDays()).isEqualTo(2);

		MealSchedule allKept = new MealSchedule(TODAY, 1, EnumSet.of(MealType.BREAKFAST),
				Set.of(new MealSlotKey(TODAY, MealType.BREAKFAST)));
		assertThat(MealPlanTrimmer.trim(allKept, List.of(), ledger(List.of(stock(PORK, "1", IngredientUnit.G))))
				.generatedDays()).isEqualTo(1);
	}

	@Test
	void 요청한_끼니가_빠진_날에서_멈춘다() {
		Set<MealType> meals = EnumSet.of(MealType.LUNCH, MealType.DINNER);
		List<PlannedSlot> slots = List.of(
				slot(1, MealType.LUNCH, fridge(PORK, "100", RecipeUnit.G)),
				slot(1, MealType.DINNER, fridge(PORK, "100", RecipeUnit.G)),
				slot(2, MealType.LUNCH, fridge(PORK, "100", RecipeUnit.G)));

		TrimResult result = MealPlanTrimmer.trim(schedule(2, meals), slots,
				ledger(List.of(stock(PORK, "1000", IngredientUnit.G))));

		assertThat(result.generatedDays()).isEqualTo(1);
	}

	@Test
	void 쓸_수_있는_재료는_남은_양을_냉장고_단위로_돌려주고_다_쓴_재료는_뺀다() {
		List<AllocatedSlot> allocated = List.of(new AllocatedSlot(TODAY.plusDays(3), List.of(
				fridge(PORK, "300", RecipeUnit.G), fridge(ONION, "1", RecipeUnit.PACK))));
		StockLedger ledger = StockLedger.of(
				List.of(stock(PORK, "1", IngredientUnit.KG), stock(ONION, "2", IngredientUnit.EA)), allocated, TODAY);

		assertThat(ledger.available()).singleElement().satisfies(stock -> {
			assertThat(stock.ingredientId()).isEqualTo(PORK);
			assertThat(stock.amount()).isEqualByComparingTo("0.7");
			assertThat(stock.unit()).isEqualTo(IngredientUnit.KG);
		});
	}

	// ---- 같은 이름 다른 줄로 넘기기(C1): 영수증·직접 등록으로 같은 재료가 두 줄일 때 ----

	private static FridgeStock named(long id, String name, String amount, IngredientUnit unit, LocalDate expiration) {
		return new FridgeStock(id, name, new BigDecimal(amount), unit, expiration);
	}

	private static SlotIngredient onion(long id) {
		return new SlotIngredient(id, "양파", BigDecimal.ONE, RecipeUnit.EA);
	}

	/** days일 동안 저녁마다 양파 1개를 쓰고, 모두 firstId 줄에 연결된 칸들(AI가 한 줄만 고른 경우). */
	private static List<PlannedSlot> onionEveryDinner(int days, long firstId) {
		List<PlannedSlot> slots = new ArrayList<>();
		for (int day = 1; day <= days; day++) {
			slots.add(slot(day, MealType.DINNER, onion(firstId)));
		}
		return slots;
	}

	@Test
	void 연결된_줄이_모자라면_같은_이름_다른_줄로_넘겨_자르지_않고_그_줄_id를_돌려준다() {
		TrimResult result = MealPlanTrimmer.trim(schedule(3, EnumSet.of(MealType.DINNER)), onionEveryDinner(3, 10L),
				ledger(List.of(named(10L, "양파", "1", IngredientUnit.EA, FAR),
						named(11L, "양파", "3", IngredientUnit.EA, FAR.plusDays(5)))));

		assertThat(result.generatedDays()).isEqualTo(3);
		assertThat(result.slots()).extracting(slot -> slot.ingredients().getFirst().fridgeIngredientId())
				.containsExactly(10L, 11L, 11L);
	}

	@Test
	void 같은_이름_줄이_여럿이면_칸에_쓸_수_있는_것_중_기한이_가장_빠른_줄로_넘긴다() {
		TrimResult result = MealPlanTrimmer.trim(schedule(2, EnumSet.of(MealType.DINNER)), onionEveryDinner(2, 10L),
				ledger(List.of(named(10L, "양파", "1", IngredientUnit.EA, FAR),
						named(11L, "양파", "3", IngredientUnit.EA, FAR.plusDays(9)),
						named(12L, "양파", "3", IngredientUnit.EA, FAR.plusDays(2)))));

		assertThat(result.slots()).extracting(slot -> slot.ingredients().getFirst().fridgeIngredientId())
				.containsExactly(10L, 12L);
	}

	@Test
	void 이름이_다르거나_단위를_셀_수_없거나_칸_날짜_전에_기한이_끝나는_줄로는_넘기지_않는다() {
		Set<MealType> dinner = EnumSet.of(MealType.DINNER);
		FridgeStock linked = named(10L, "양파", "1", IngredientUnit.EA, FAR);

		assertThat(MealPlanTrimmer.trim(schedule(2, dinner), onionEveryDinner(2, 10L),
				ledger(List.of(linked, named(11L, "대파", "3", IngredientUnit.EA, FAR)))).generatedDays())
				.isEqualTo(1);
		assertThat(MealPlanTrimmer.trim(schedule(2, dinner), onionEveryDinner(2, 10L),
				ledger(List.of(linked, named(11L, "양파", "500", IngredientUnit.G, FAR)))).generatedDays())
				.isEqualTo(1);
		// 2일째 칸 날짜(TODAY + 1) 전에 끝나는 줄
		assertThat(MealPlanTrimmer.trim(schedule(2, dinner), onionEveryDinner(2, 10L),
				ledger(List.of(linked, named(11L, "양파", "3", IngredientUnit.EA, TODAY)))).generatedDays())
				.isEqualTo(1);
	}

	@Test
	void 연결된_줄로_충분하면_다른_줄로_넘기지_않는다() {
		TrimResult result = MealPlanTrimmer.trim(schedule(2, EnumSet.of(MealType.DINNER)), onionEveryDinner(2, 11L),
				ledger(List.of(named(10L, "양파", "5", IngredientUnit.EA, TODAY.plusDays(3)),
						named(11L, "양파", "3", IngredientUnit.EA, FAR))));

		assertThat(result.slots()).extracting(slot -> slot.ingredients().getFirst().fridgeIngredientId())
				.containsExactly(11L, 11L);
	}
}
