package com.remake.mealplan.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.mealplan.domain.MealPlanDishSelector.KnownMeal;
import com.remake.mealplan.domain.MealPlanDishSelector.PlanResult;
import com.remake.mealplan.domain.MealPlanDishSelector.Request;
import com.remake.mealplan.domain.MealPlanDishSelector.Selected;
import com.remake.recipe.domain.RecipeUnit;
import com.remake.user.domain.AllergenCode;

class MealPlanDishSelectorTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 3, 4);
	private static final Set<MealType> LUNCH = Set.of(MealType.LUNCH);
	private static final Set<MealType> ALL_MEALS = Set.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER);

	private static final MealPlanIngredientNames NAMES = new MealPlanIngredientNames(rules());
	/** 살 재료 사전 단위(테스트용): 양파 EA, 쌀 KG, 계란 EA, 그 밖 G. */
	private static final MealPlanPurchaseUnits UNITS = (name, category) -> switch (name) {
		case "양파", "계란" -> IngredientUnit.EA;
		case "쌀" -> IngredientUnit.KG;
		default -> IngredientUnit.G;
	};

	private static MealPlanCombinationRules rules() {
		Map<String, IngredientCategoryCode> catalog = new HashMap<>();
		catalog.put("돼지고기", IngredientCategoryCode.MEAT);
		catalog.put("새우", IngredientCategoryCode.SEAFOOD);
		catalog.put("양파", IngredientCategoryCode.VEGETABLE);
		catalog.put("대파", IngredientCategoryCode.VEGETABLE);
		catalog.put("애호박", IngredientCategoryCode.VEGETABLE);
		catalog.put("김치", IngredientCategoryCode.SIDE_DISH);
		catalog.put("쌀", IngredientCategoryCode.GRAIN);
		catalog.put("계란", IngredientCategoryCode.DAIRY_EGG);
		catalog.put("간장", IngredientCategoryCode.SEASONING);
		catalog.put("굴소스", IngredientCategoryCode.SEASONING);
		catalog.put("쇠고기", IngredientCategoryCode.MEAT);
		catalog.put("쇠고기다시다", IngredientCategoryCode.SEASONING);
		catalog.put("두부", IngredientCategoryCode.BEAN_TOFU);
		catalog.put("두부조림", IngredientCategoryCode.SIDE_DISH);
		catalog.put("계란장조림", IngredientCategoryCode.SIDE_DISH);
		catalog.put("배추", IngredientCategoryCode.VEGETABLE);
		catalog.put("양배추", IngredientCategoryCode.VEGETABLE);
		// 무리: 고기 부위(돼지고기)와, 쓰지 않는 무리(김치 ↔ 깍두기, #746)
		Map<String, String> groups = Map.of("돼지고기", "돼지고기", "삼겹살", "돼지고기", "목살", "돼지고기", "김치", "김치",
				"깍두기", "김치");
		return new MealPlanCombinationRules(catalog, Map.of("소고기", "쇠고기"), Map.of(), groups, Set.of());
	}

	private static MealPlanDish dish(String key, String name, String code, int minutes, Set<MealType> meals,
			List<String> required, List<String> side) {
		return MealPlanDish.catalog(key, name, code, minutes, meals, required, side, false, 0, null);
	}

	private static MealPlanDishSelector selector(MealPlanDish... dishes) {
		return new MealPlanDishSelector(List.of(dishes), NAMES, new MealPlanPortions(NAMES), UNITS);
	}

	private static FridgeStock stock(long id, String name, String amount, IngredientUnit unit, int expiresInDays,
			IngredientCategoryCode category) {
		return new FridgeStock(id, name, new BigDecimal(amount), unit, TODAY.plusDays(expiresInDays), category);
	}

	private static StockLedger ledger(FridgeStock... stocks) {
		return StockLedger.of(List.of(stocks), List.of(), TODAY);
	}

	private static Request request(MealPurpose purpose, int servings, AllergenCode... allergens) {
		return new Request(purpose, servings, AllergenIngredients.of(List.of(allergens)), List.of(), Set.of(), 7L);
	}

	private static MealSchedule schedule(int days, Set<MealType> meals) {
		return new MealSchedule(TODAY, days, meals, Set.of());
	}

	private static SlotIngredient line(Selected selected, String name) {
		return selected.ingredients().stream().filter(i -> i.name().equals(name)).findFirst().orElseThrow();
	}

	private static final MealPlanDish JEYUK = dish("E1-1", "제육볶음", "M01", 20, Set.of(MealType.LUNCH, MealType.DINNER),
			List.of("돼지고기"), List.of("양파", "대파"));
	private static final MealPlanDish KIMCHI_STEW = dish("E2-1", "김치찌개", "S01", 20,
			Set.of(MealType.LUNCH, MealType.DINNER), List.of("김치"), List.of("대파"));

	@Test
	void 필수_재료가_1인분_곱하기_인원만큼_남아야_고른다() {
		// 2인분 돼지고기 200g이 필요한데 150g뿐 → 김치찌개
		PlanResult result = selector(JEYUK, KIMCHI_STEW).selectPlan(schedule(1, LUNCH),
				ledger(stock(1L, "돼지고기", "150", IngredientUnit.G, 5, IngredientCategoryCode.MEAT),
						stock(2L, "김치", "500", IngredientUnit.G, 30, IngredientCategoryCode.SIDE_DISH)),
				request(MealPurpose.BALANCED, 2));

		assertThat(result.days()).isEqualTo(1);
		Selected lunch = result.selected().getFirst();
		assertThat(lunch.dish().name()).isEqualTo("김치찌개");
		assertThat(line(lunch, "김치")).satisfies(i -> {
			assertThat(i.fridgeIngredientId()).isEqualTo(2L);
			assertThat(i.amount()).isEqualByComparingTo("200");
			assertThat(i.unit()).isEqualTo(RecipeUnit.G);
		});
		assertThat(result.ledger().available()).filteredOn(s -> s.ingredientId() == 2L).singleElement()
				.satisfies(s -> assertThat(s.amount()).isEqualByComparingTo("300"));
	}

	@Test
	void 곁재료가_없으면_요리를_빼지_않고_사전_단위로_필요량을_살_재료로_둔다() {
		PlanResult result = selector(JEYUK).selectPlan(schedule(1, LUNCH),
				ledger(stock(1L, "돼지고기", "500", IngredientUnit.G, 5, IngredientCategoryCode.MEAT),
						stock(2L, "양파", "0.5", IngredientUnit.EA, 5, IngredientCategoryCode.VEGETABLE)),
				request(MealPurpose.BALANCED, 2));

		Selected lunch = result.selected().getFirst();
		assertThat(line(lunch, "돼지고기").amount()).isEqualByComparingTo("200");
		// 양파 0.5개가 있지만 2인분 0.6개에 모자라 전부 산다(Q2)
		assertThat(line(lunch, "양파")).satisfies(i -> {
			assertThat(i.usesFridge()).isFalse();
			assertThat(i.amount()).isEqualByComparingTo("0.6");
			assertThat(i.unit()).isEqualTo(RecipeUnit.EA);
			assertThat(i.isShortage()).isTrue();
		});
		assertThat(line(lunch, "대파").isShortage()).isTrue();
	}

	@Test
	void 쌀_계란_기본_양념은_냉장고에_없어도_고르고_기본_양념은_약간으로_둔다() {
		MealPlanDish friedRice = dish("E3-1", "김치볶음밥", "R03", 15, Set.of(MealType.LUNCH),
				List.of("쌀", "김치", "간장"), List.of("계란"));

		Selected lunch = selector(friedRice).selectPlan(schedule(1, LUNCH),
				ledger(stock(1L, "김치", "500", IngredientUnit.G, 30, IngredientCategoryCode.SIDE_DISH)),
				request(MealPurpose.BALANCED, 2)).selected().getFirst();

		assertThat(line(lunch, "쌀")).satisfies(i -> {
			assertThat(i.usesFridge()).isFalse();
			assertThat(i.amount()).isEqualByComparingTo("0.16");
			assertThat(i.unit()).isEqualTo(RecipeUnit.KG);
		});
		assertThat(line(lunch, "계란").amount()).isEqualByComparingTo("2");
		assertThat(line(lunch, "간장")).satisfies(i -> {
			assertThat(i.unit()).isEqualTo(RecipeUnit.TO_TASTE);
			assertThat(i.isShortage()).isFalse();
		});
	}

	@Test
	void 냉장고_재료를_양_있게_하나도_쓰지_않는_요리는_고르지_않는다() {
		MealPlanDish eggRice = dish("B1-1", "계란밥", "R02", 10, Set.of(MealType.LUNCH), List.of("쌀", "계란", "간장"),
				List.of());

		// 냉장고에 계란이 없으면 쌀·계란·간장 모두 예외라 냉장고 재료를 쓰지 않는다(#78) → 하루도 못 만듦
		assertThat(selector(eggRice).selectPlan(schedule(2, LUNCH), ledger(), request(MealPurpose.BALANCED, 1))
				.days()).isZero();
		PlanResult withEggs = selector(eggRice).selectPlan(schedule(2, LUNCH),
				ledger(stock(1L, "달걀", "10", IngredientUnit.EA, 10, IngredientCategoryCode.DAIRY_EGG)),
				request(MealPurpose.BALANCED, 1));
		assertThat(withEggs.days()).isEqualTo(2);
		assertThat(line(withEggs.selected().getFirst(), "달걀").fridgeIngredientId()).isEqualTo(1L);
	}

	@Test
	void 필수_재료_알레르기면_요리를_빼고_곁재료면_그_곁재료만_빼되_3가지가_안_되면_요리를_뺀다() {
		MealPlanDish shrimpSide = dish("E1-2", "돼지고기새우볶음", "M01", 20, Set.of(MealType.LUNCH), List.of("돼지고기"),
				List.of("새우", "양파"));
		MealPlanDish shrimpSideRich = dish("E1-3", "돼지고기채소볶음", "M01", 20, Set.of(MealType.LUNCH),
				List.of("돼지고기", "양파"), List.of("새우", "대파"));
		MealPlanDish shrimpMain = dish("E1-4", "새우볶음", "M01", 20, Set.of(MealType.LUNCH), List.of("새우"),
				List.of("양파"));
		StockLedger fridge = ledger(stock(1L, "돼지고기", "500", IngredientUnit.G, 5, IngredientCategoryCode.MEAT),
				stock(2L, "양파", "3", IngredientUnit.EA, 5, IngredientCategoryCode.VEGETABLE),
				stock(3L, "새우", "500", IngredientUnit.G, 5, IngredientCategoryCode.SEAFOOD));

		PlanResult result = selector(shrimpSide, shrimpSideRich, shrimpMain).selectPlan(schedule(3, LUNCH), fridge,
				request(MealPurpose.BALANCED, 1, AllergenCode.SHRIMP));

		assertThat(result.selected()).extracting(s -> s.dish().name()).containsOnly("돼지고기채소볶음");
		assertThat(result.selected()).allSatisfy(s -> assertThat(s.ingredients()).extracting(SlotIngredient::name)
				.doesNotContain("새우"));
	}

	@Test
	void 목적_조건으로_거른다() {
		MealPlanDish pancake = MealPlanDish.catalog("E4-1", "애호박전", "M06", 15, Set.of(MealType.LUNCH),
				List.of("애호박"), List.of("양파", "대파"), false, 3, null);
		MealPlanDish slowStew = MealPlanDish.catalog("E4-2", "돼지고기채소찜", "M08", 40, Set.of(MealType.LUNCH),
				List.of("돼지고기"), List.of("애호박", "양파"), true, 2, null);
		MealPlanDish quickSalad = MealPlanDish.catalog("E4-3", "양파무침", "M05", 10, Set.of(MealType.LUNCH),
				List.of("양파"), List.of(), false, 1, null);
		StockLedger fridge = ledger(stock(1L, "돼지고기", "500", IngredientUnit.G, 5, IngredientCategoryCode.MEAT),
				stock(2L, "애호박", "3", IngredientUnit.EA, 5, IngredientCategoryCode.VEGETABLE),
				stock(3L, "양파", "3", IngredientUnit.EA, 5, IngredientCategoryCode.VEGETABLE));
		MealPlanDishSelector selector = selector(pancake, slowStew, quickSalad);

		// 다이어트: 전(M06)·채소 1가지는 빠짐 / 고단백: 단백질 재료 요리만 / 간편: 점심 20분 이하
		assertThat(selector.selectPlan(schedule(1, LUNCH), fridge, request(MealPurpose.DIET, 1)).selected())
				.extracting(s -> s.dish().name()).containsExactly("돼지고기채소찜");
		assertThat(selector.selectPlan(schedule(1, LUNCH), fridge, request(MealPurpose.HIGH_PROTEIN, 1)).selected())
				.extracting(s -> s.dish().name()).containsExactly("돼지고기채소찜");
		assertThat(selector.selectPlan(schedule(1, LUNCH), fridge, request(MealPurpose.SIMPLE, 1)).selected())
				.extracting(s -> s.dish().name()).isSubsetOf("애호박전", "양파무침");
	}

	@Test
	void 같은_요리는_다른_후보가_있으면_다시_고르지_않고_없으면_그대로_고른다() {
		StockLedger fridge = ledger(stock(1L, "돼지고기", "2000", IngredientUnit.G, 10, IngredientCategoryCode.MEAT),
				stock(2L, "김치", "2000", IngredientUnit.G, 30, IngredientCategoryCode.SIDE_DISH));

		PlanResult two = selector(JEYUK, KIMCHI_STEW).selectPlan(schedule(2, LUNCH), fridge,
				request(MealPurpose.BALANCED, 1));
		assertThat(two.selected()).extracting(s -> s.dish().name()).containsExactlyInAnyOrder("제육볶음", "김치찌개");

		PlanResult only = selector(JEYUK).selectPlan(schedule(3, LUNCH), fridge, request(MealPurpose.BALANCED, 1));
		assertThat(only.days()).isEqualTo(3);
	}

	/** 냉장고 재료를 넷 쓰는 요리(F 1)와 하나 쓰는 요리(F 0.25). 점수 차 0.75라 무작위 범위(0.5) 밖이다(#747). */
	private static final MealPlanDish PORK_STIR = dish("E40-1", "돼지고기애호박볶음", "M01", 20,
			Set.of(MealType.LUNCH, MealType.DINNER), List.of("돼지고기"), List.of("양파", "대파", "애호박"));
	private static final MealPlanDish PLAIN_KIMCHI_STEW = dish("E40-2", "김치국", "S02", 20,
			Set.of(MealType.LUNCH, MealType.DINNER), List.of("김치"), List.of());

	private static StockLedger richLedger() {
		return ledger(stock(1L, "돼지고기", "1000", IngredientUnit.G, 9, IngredientCategoryCode.MEAT),
				stock(2L, "양파", "5", IngredientUnit.EA, 9, IngredientCategoryCode.VEGETABLE),
				stock(3L, "대파", "1", IngredientUnit.BUNCH, 9, IngredientCategoryCode.VEGETABLE),
				stock(4L, "애호박", "2", IngredientUnit.EA, 9, IngredientCategoryCode.VEGETABLE),
				stock(5L, "김치", "1000", IngredientUnit.G, 9, IngredientCategoryCode.SIDE_DISH));
	}

	private static Request withKnown(KnownMeal... known) {
		return new Request(MealPurpose.BALANCED, 1, AllergenIngredients.of(List.of()), List.of(known), Set.of(), 7L);
	}

	@Test
	void 후보가_모두_반복이면_같은_날_나온_요리는_다른_후보가_있을_때_고르지_않는다() {
		// 점심에 돼지고기애호박볶음, 어제 저녁에 김치국. 점수는 돼지고기애호박볶음이 높지만 같은 날이라 김치국(#747)
		Selected dinner = selector(PORK_STIR, PLAIN_KIMCHI_STEW).selectPlan(schedule(1, Set.of(MealType.DINNER)),
				richLedger(), withKnown(new KnownMeal(TODAY, MealType.LUNCH, "돼지고기애호박볶음", List.of()),
						new KnownMeal(TODAY.minusDays(1), MealType.DINNER, "김치국", List.of())))
				.selected().getFirst();

		assertThat(dinner.dish().name()).isEqualTo("김치국");
	}

	@Test
	void 후보가_모두_반복이면_나온_횟수가_적은_요리를_고른다() {
		// 돼지고기애호박볶음은 두 번, 김치국은 한 번 나왔다(모두 일곱 칸 넘게 전이라 반복 감점은 같음)
		Selected dinner = selector(PORK_STIR, PLAIN_KIMCHI_STEW).selectPlan(schedule(1, Set.of(MealType.DINNER)),
				richLedger(), withKnown(new KnownMeal(TODAY.minusDays(5), MealType.LUNCH, "돼지고기애호박볶음", List.of()),
						new KnownMeal(TODAY.minusDays(6), MealType.LUNCH, "돼지고기애호박볶음", List.of()),
						new KnownMeal(TODAY.minusDays(4), MealType.DINNER, "김치국", List.of())))
				.selected().getFirst();

		assertThat(dinner.dish().name()).isEqualTo("김치국");
	}

	@Test
	void 이미_정해진_칸과_같은_요리를_피하고_아침은_하루_앞뒤_아침과_주된_재료가_겹치지_않게_한다() {
		MealPlanDish eggToast = dish("B5-1", "계란토스트", "P01", 10, Set.of(MealType.BREAKFAST), List.of("계란", "식빵"),
				List.of());
		MealPlanDish scrambled = dish("B6-1", "스크램블에그", "L01", 10, Set.of(MealType.BREAKFAST), List.of("계란"),
				List.of("양파"));
		MealPlanDish kimchiPorridge = dish("B2-1", "김치죽", "R04", 15, Set.of(MealType.BREAKFAST), List.of("쌀", "김치"),
				List.of());
		StockLedger fridge = ledger(stock(1L, "계란", "30", IngredientUnit.EA, 10, IngredientCategoryCode.DAIRY_EGG),
				stock(2L, "식빵", "10", IngredientUnit.EA, 10, IngredientCategoryCode.GRAIN),
				stock(3L, "김치", "1000", IngredientUnit.G, 30, IngredientCategoryCode.SIDE_DISH));
		// 어제 아침 계란토스트(직전 식단표)
		List<KnownMeal> known = List.of(new KnownMeal(TODAY.minusDays(1), MealType.BREAKFAST, "계란토스트", List.of()));

		Selected breakfast = selector(eggToast, scrambled, kimchiPorridge).selectPlan(
				schedule(1, Set.of(MealType.BREAKFAST)), fridge,
				new Request(MealPurpose.BALANCED, 1, AllergenIngredients.of(List.of()), known, Set.of(), 7L))
				.selected().getFirst();

		assertThat(breakfast.dish().name()).isEqualTo("김치죽");
	}

	@Test
	void 소비기한이_칸_날짜_전에_끝나는_재료는_쓰지_않아_그날에서_멈춘다() {
		PlanResult result = selector(JEYUK).selectPlan(schedule(4, LUNCH),
				ledger(stock(1L, "돼지고기", "2000", IngredientUnit.G, 1, IngredientCategoryCode.MEAT)),
				request(MealPurpose.BALANCED, 1));

		assertThat(result.days()).isEqualTo(2);
		assertThat(result.selected()).extracting(Selected::date).containsExactly(TODAY, TODAY.plusDays(1));
	}

	@Test
	void 이름이_같은_냉장고_줄은_기한이_빠른_것부터_쓰고_모자라면_다음_줄을_쓴다() {
		PlanResult result = selector(JEYUK).selectPlan(schedule(2, LUNCH),
				ledger(stock(1L, "돼지고기", "150", IngredientUnit.G, 2, IngredientCategoryCode.MEAT),
						stock(2L, "돼지고기", "1000", IngredientUnit.G, 9, IngredientCategoryCode.MEAT)),
				request(MealPurpose.BALANCED, 1));

		assertThat(result.selected()).extracting(s -> s.ingredients().getFirst().fridgeIngredientId())
				.containsExactly(1L, 2L);
	}

	@Test
	void 기본이_아닌_양념은_기한만_보고_약간으로_냉장고에_붙인다() {
		MealPlanDish oyster = dish("E5-1", "굴소스돼지고기볶음", "M01", 20, Set.of(MealType.LUNCH),
				List.of("돼지고기", "굴소스"), List.of());

		Selected lunch = selector(oyster).selectPlan(schedule(1, LUNCH),
				ledger(stock(1L, "돼지고기", "500", IngredientUnit.G, 5, IngredientCategoryCode.MEAT),
						stock(2L, "굴소스", "1", IngredientUnit.EA, 90, IngredientCategoryCode.SEASONING)),
				request(MealPurpose.BALANCED, 2)).selected().getFirst();

		assertThat(line(lunch, "굴소스")).satisfies(i -> {
			assertThat(i.fridgeIngredientId()).isEqualTo(2L);
			assertThat(i.unit()).isEqualTo(RecipeUnit.TO_TASTE);
		});
	}

	@Test
	void 칸_교체는_지금_요리를_빼고_고르며_다른_후보가_없으면_비어_있다() {
		StockLedger fridge = ledger(stock(1L, "돼지고기", "500", IngredientUnit.G, 5, IngredientCategoryCode.MEAT),
				stock(2L, "김치", "500", IngredientUnit.G, 30, IngredientCategoryCode.SIDE_DISH));

		assertThat(selector(JEYUK, KIMCHI_STEW)
				.selectSlot(TODAY, MealType.DINNER, fridge, request(MealPurpose.BALANCED, 1), current("제육볶음")))
				.hasValueSatisfying(r -> assertThat(r.selected().dish().name()).isEqualTo("김치찌개"));
		assertThat(selector(JEYUK).selectSlot(TODAY, MealType.DINNER, fridge, request(MealPurpose.BALANCED, 1),
				current("제육볶음"))).isEmpty();
	}

	/** 칸 교체의 지금 칸(오늘 저녁). */
	private static KnownMeal current(String title, String... ingredientNames) {
		return new KnownMeal(TODAY, MealType.DINNER, title, List.of(ingredientNames));
	}

	@Test
	void 칸_교체는_지금_요리와_같은_유형_주된_재료인_요리를_다른_후보가_있으면_고르지_않는다() {
		// 지금 요리를 반복 비교에 넣는다(#707 B3). 묵은지김치찌개는 김치찌개와 유형(S01)·주된 재료(김치)가 같아 같은 요리로 걸러진다
		MealPlanDish kimchiStew = dish("E2-1", "김치찌개", "S01", 20, ALL_MEALS, List.of("김치"), List.of());
		MealPlanDish agedKimchiStew = dish("E2-9", "묵은지김치찌개", "S01", 20, ALL_MEALS, List.of("김치"), List.of());
		MealPlanDish omelet = dish("B3-9", "계란말이", "L02", 20, ALL_MEALS, List.of("계란"), List.of());
		StockLedger fridge = ledger(stock(1L, "김치", "500", IngredientUnit.G, 10, IngredientCategoryCode.SIDE_DISH),
				stock(2L, "계란", "10", IngredientUnit.EA, 10, IngredientCategoryCode.DAIRY_EGG));

		for (long seed = 1; seed <= 20; seed++) {
			Request request = new Request(MealPurpose.BALANCED, 1, AllergenIngredients.of(List.of()), List.of(),
					Set.of(), seed);
			assertThat(selector(kimchiStew, agedKimchiStew, omelet).selectSlot(TODAY, MealType.DINNER, fridge, request,
					current("김치찌개", "김치")).orElseThrow().selected().dish().name()).as("seed %d", seed)
					.isEqualTo("계란말이");
		}
		// 다른 후보가 없으면 같은 요리라도 고른다(제목이 같은 지금 요리만 늘 뺀다)
		assertThat(selector(kimchiStew, agedKimchiStew).selectSlot(TODAY, MealType.DINNER, fridge,
				request(MealPurpose.BALANCED, 1), current("김치찌개", "김치"))).hasValueSatisfying(
						r -> assertThat(r.selected().dish().name()).isEqualTo("묵은지김치찌개"));
	}

	@Test
	void 칸_교체는_요리_목록에_없는_지금_요리와_주된_재료가_겹치는_요리를_후순위로_둔다() {
		// #707 전 AI가 지은 제목은 요리 목록에 없어 재료 이름만 주된 재료로 비교한다(이름으로 유형을 짐작하지 않음).
		// 김치찌개는 지금 요리와 김치가 겹쳐 비슷함 0.4 × 가중 1 × R 계수 −2 = −0.8점으로 후보 범위(0.5) 밖이다
		MealPlanDish kimchiStew = dish("E2-1", "김치찌개", "S01", 20, ALL_MEALS, List.of("김치"), List.of());
		MealPlanDish omelet = dish("B3-9", "계란말이", "L02", 20, ALL_MEALS, List.of("계란"), List.of());
		StockLedger fridge = ledger(stock(1L, "김치", "500", IngredientUnit.G, 10, IngredientCategoryCode.SIDE_DISH),
				stock(2L, "계란", "10", IngredientUnit.EA, 10, IngredientCategoryCode.DAIRY_EGG));

		for (long seed = 1; seed <= 20; seed++) {
			Request request = new Request(MealPurpose.BALANCED, 1, AllergenIngredients.of(List.of()), List.of(),
					Set.of(), seed);
			assertThat(selector(kimchiStew, omelet).selectSlot(TODAY, MealType.DINNER, fridge, request,
					current("돼지고기 김치찌개", "돼지고기", "김치", "두부", "대파")).orElseThrow().selected().dish().name())
					.as("seed %d", seed).isEqualTo("계란말이");
		}
	}

	@Test
	void 칸_교체를_거듭해도_씨앗이_가까워_두_요리만_오가지_않는다() {
		// 점수가 같은 세 요리. 교체 씨앗(31 × 칸 id + 지금 레시피 id)은 새 레시피가 생길 때마다 조금씩만 커진다.
		// java.util.Random이면 후보가 2개일 때 늘 같은 자리가 뽑혀 두 요리만 오갔다(#707 A2)
		List<MealPlanDish> three = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			three.add(dish("E9-" + i, "돼지고기요리" + i, "M0" + i, 20, ALL_MEALS, List.of("돼지고기"), List.of("양파")));
		}
		MealPlanDishSelector selector = new MealPlanDishSelector(three, NAMES, new MealPlanPortions(NAMES), UNITS);
		StockLedger fridge = ledger(stock(1L, "돼지고기", "5000", IngredientUnit.G, 10, IngredientCategoryCode.MEAT));
		long slotId = 40L;
		long recipeId = 1000L;
		String current = "돼지고기요리0";
		Set<String> picked = new HashSet<>();

		for (int replace = 0; replace < 12; replace++) {
			Request request = new Request(MealPurpose.BALANCED, 1, AllergenIngredients.of(List.of()), List.of(),
					Set.of(), 31L * slotId + recipeId);
			String excluded = current;
			current = selector.selectSlot(TODAY, MealType.DINNER, fridge, request, current(excluded, "돼지고기", "양파"))
					.orElseThrow().selected().dish().name();
			assertThat(current).isNotEqualTo(excluded);
			picked.add(current);
			recipeId++;
		}

		// 처음 요리(0)도 다시 나오고, 세 요리가 모두 뽑힌다
		assertThat(picked).containsExactlyInAnyOrder("돼지고기요리0", "돼지고기요리1", "돼지고기요리2");
	}

	@Test
	void 같은_입력과_씨앗이면_결과가_같다() {
		List<MealPlanDish> many = new ArrayList<>();
		for (int i = 0; i < 8; i++) {
			many.add(dish("E9-" + i, "돼지고기요리" + i, "M0" + i, 20, ALL_MEALS, List.of("돼지고기"), List.of("양파")));
		}
		MealPlanDishSelector selector = new MealPlanDishSelector(many, NAMES, new MealPlanPortions(NAMES), UNITS);
		StockLedger fridge = ledger(stock(1L, "돼지고기", "5000", IngredientUnit.G, 10, IngredientCategoryCode.MEAT));

		PlanResult a = selector.selectPlan(schedule(3, ALL_MEALS), fridge, request(MealPurpose.BALANCED, 1));
		PlanResult b = selector.selectPlan(schedule(3, ALL_MEALS), fridge, request(MealPurpose.BALANCED, 1));

		assertThat(a.days()).isEqualTo(3);
		assertThat(a.selected()).extracting(s -> s.dish().key())
				.containsExactlyElementsOf(b.selected().stream().map(s -> s.dish().key()).toList());
	}

	@Test
	void 양념_냉장고_줄은_양념이_아닌_재료에_붙지_않는다() {
		// 쇠고기다시다(양념)에 "쇠고기"가 들어 있어도 소고기 대신 붙지 않는다(#707 A1)
		MealPlanDish beefSoup = dish("E6-1", "소고기무국", "S02", 20, Set.of(MealType.LUNCH), List.of("소고기"),
				List.of("대파"));
		FridgeStock dashida = stock(1L, "쇠고기다시다", "100", IngredientUnit.G, 2, IngredientCategoryCode.SEASONING);
		FridgeStock greenOnion = stock(2L, "대파", "1", IngredientUnit.BUNCH, 9, IngredientCategoryCode.VEGETABLE);

		assertThat(selector(beefSoup).selectPlan(schedule(1, LUNCH), ledger(dashida, greenOnion),
				request(MealPurpose.BALANCED, 1)).days()).isZero();
		Selected withBeef = selector(beefSoup).selectPlan(schedule(1, LUNCH), ledger(dashida, greenOnion,
				stock(3L, "소고기", "1000", IngredientUnit.G, 9, IngredientCategoryCode.MEAT)),
				request(MealPurpose.BALANCED, 1)).selected().getFirst();
		assertThat(withBeef.ingredients()).extracting(SlotIngredient::fridgeIngredientId).contains(3L).doesNotContain(1L);
	}

	@Test
	void 이름이_같은_냉장고_줄을_기한이_더_빠른_포함_줄보다_먼저_쓴다() {
		// 계란장조림(반찬, 기한 빠름)보다 이름이 같은 계란을 먼저 쓴다. 카테고리도 달라 포함으로도 맞지 않는다(#707 A2)
		MealPlanDish scrambled = dish("B6-1", "스크램블에그", "L01", 10, Set.of(MealType.BREAKFAST), List.of("계란"),
				List.of("양파"));
		Selected breakfast = selector(scrambled).selectPlan(schedule(1, Set.of(MealType.BREAKFAST)),
				ledger(stock(1L, "계란장조림", "300", IngredientUnit.G, 1, IngredientCategoryCode.SIDE_DISH),
						stock(2L, "계란", "10", IngredientUnit.EA, 9, IngredientCategoryCode.DAIRY_EGG)),
				request(MealPurpose.BALANCED, 1)).selected().getFirst();

		assertThat(line(breakfast, "계란").fridgeIngredientId()).isEqualTo(2L);
	}

	@Test
	void 포함으로는_같은_카테고리만_맞추고_막는_짝은_맞추지_않는다() {
		MealPlanDish tofu = dish("E7-1", "두부부침", "M06", 15, Set.of(MealType.LUNCH), List.of("두부"), List.of("대파"));
		MealPlanDish napaCabbage = dish("E7-2", "배추전", "M06", 15, Set.of(MealType.LUNCH), List.of("배추"),
				List.of("대파"));
		FridgeStock greenOnion = stock(9L, "대파", "1", IngredientUnit.BUNCH, 9, IngredientCategoryCode.VEGETABLE);

		// 두부조림은 반찬이라 두부로 맞추지 않는다
		assertThat(selector(tofu).selectPlan(schedule(1, LUNCH), ledger(greenOnion,
				stock(1L, "두부조림", "300", IngredientUnit.G, 5, IngredientCategoryCode.SIDE_DISH)),
				request(MealPurpose.BALANCED, 1)).days()).isZero();
		// 양배추는 같은 채소지만 배추와 다른 재료(막는 짝)
		assertThat(selector(napaCabbage).selectPlan(schedule(1, LUNCH), ledger(greenOnion,
				stock(2L, "양배추", "1", IngredientUnit.EA, 5, IngredientCategoryCode.VEGETABLE)),
				request(MealPurpose.BALANCED, 1)).days()).isZero();
	}

	@Test
	void 냉장고_부위_이름은_무리의_넓은_이름_요리_재료에_붙는다() {
		// 요리의 돼지고기를 냉장고 삼겹살로 채운다. 줄 이름은 냉장고 이름, 양은 고기 1인분 100g × 2인분(#746)
		PlanResult result = selector(JEYUK, KIMCHI_STEW).selectPlan(schedule(1, LUNCH),
				ledger(stock(1L, "삼겹살", "500", IngredientUnit.G, 5, IngredientCategoryCode.MEAT)),
				request(MealPurpose.BALANCED, 2));

		assertThat(result.days()).isEqualTo(1);
		Selected lunch = result.selected().getFirst();
		assertThat(lunch.dish().name()).isEqualTo("제육볶음");
		assertThat(line(lunch, "삼겹살")).satisfies(i -> {
			assertThat(i.fridgeIngredientId()).isEqualTo(1L);
			assertThat(i.amount()).isEqualByComparingTo("200");
		});
	}

	@Test
	void 이름이_같은_줄을_부위_무리_줄보다_먼저_쓰고_고기가_아닌_무리는_쓰지_않는다() {
		// 기한이 빠른 목살보다 이름이 같은 돼지고기를 먼저 쓴다
		Selected lunch = selector(JEYUK).selectPlan(schedule(1, LUNCH),
				ledger(stock(1L, "목살", "500", IngredientUnit.G, 1, IngredientCategoryCode.MEAT),
						stock(2L, "돼지고기", "500", IngredientUnit.G, 9, IngredientCategoryCode.MEAT)),
				request(MealPurpose.BALANCED, 1)).selected().getFirst();
		assertThat(line(lunch, "돼지고기").fridgeIngredientId()).isEqualTo(2L);

		// 김치 무리는 쓰지 않아 깍두기로 김치찌개를 만들지 않는다
		assertThat(selector(KIMCHI_STEW).selectPlan(schedule(1, LUNCH),
				ledger(stock(3L, "깍두기", "500", IngredientUnit.G, 9, IngredientCategoryCode.SIDE_DISH)),
				request(MealPurpose.BALANCED, 1)).days()).isZero();
	}
}
