package com.remake.mealplan.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.recipe.domain.RecipeUnit;

// 주재료 서버 배정(12-07 식단표 정밀 분석 D4): 칸마다 주재료와 양을 서버가 정한다.
class MealPlanMainAssignmentTest {

	private static final LocalDate START = LocalDate.of(2026, 12, 8);
	private static final LocalDate FAR = START.plusDays(30);
	private static final Set<MealType> THREE_MEALS = EnumSet.allOf(MealType.class);

	private static FridgeStock stock(long id, String name, String amount, IngredientUnit unit,
			IngredientCategoryCode category, LocalDate expiry) {
		return new FridgeStock(id, name, new BigDecimal(amount), unit, expiry, category);
	}

	private static FridgeStock pork(String grams) {
		return stock(1L, "돼지고기", grams, IngredientUnit.G, IngredientCategoryCode.MEAT, FAR);
	}

	private static FridgeStock egg(String count) {
		return stock(2L, "달걀", count, IngredientUnit.EA, IngredientCategoryCode.DAIRY_EGG, FAR);
	}

	private static FridgeStock tofu(String count) {
		return stock(3L, "두부", count, IngredientUnit.EA, IngredientCategoryCode.BEAN_TOFU, FAR);
	}

	private static final FridgeStock ONION = stock(9L, "양파", "5", IngredientUnit.EA, IngredientCategoryCode.VEGETABLE,
			FAR);

	private static MealSchedule schedule(int days, Set<MealType> meals) {
		return new MealSchedule(START, days, meals, Set.of());
	}

	private static Long mainOn(MealPlanMainAssignment.Result result, int day, MealType mealType) {
		MealPlanMainAssignment.Assigned assigned = result.slots().get(new MealSlotKey(START.plusDays(day - 1), mealType));
		return assigned == null ? null : assigned.ingredientId();
	}

	@Test
	void 주재료_끼니_수만큼만_배정하고_하루를_다_채울_수_없는_날부터는_배정하지_않는다() {
		// 2인분: 돼지고기 1000g = 5끼, 달걀 6개 = 3끼, 두부 1.3모 = 2끼 → 10끼 = 3일(9칸), 4일째는 1칸만 남아 비운다. 채소는 후보가 아니다
		MealPlanMainAssignment.Result result = MealPlanMainAssignment.assign(schedule(7, THREE_MEALS),
				List.of(pork("1000"), egg("6"), tofu("1.3"), ONION), 2, MealPurpose.BALANCED);

		assertThat(result.slots()).hasSize(9);
		assertThat(result.days()).isEqualTo(3);
		assertThat(result.slots().values()).noneMatch(assigned -> assigned.ingredientId() == 9L);
		Map<Long, Long> uses = result.slots().values().stream()
				.collect(Collectors.groupingBy(MealPlanMainAssignment.Assigned::ingredientId, Collectors.counting()));
		assertThat(uses.get(1L)).isLessThanOrEqualTo(5);
		assertThat(uses.get(2L)).isLessThanOrEqualTo(3);
		assertThat(uses.get(3L)).isLessThanOrEqualTo(2);
	}

	@Test
	void 같은_날은_주재료가_겹치지_않고_아침은_계란_두부를_먼저_쓰고_어제_같은_끼니와_다르게_고른다() {
		MealPlanMainAssignment.Result result = MealPlanMainAssignment.assign(schedule(3, THREE_MEALS),
				List.of(pork("1000"), egg("10"), tofu("2")), 2, MealPurpose.BALANCED);

		for (int day = 1; day <= 3; day++) {
			Set<Long> mains = Set.of(mainOn(result, day, MealType.BREAKFAST), mainOn(result, day, MealType.LUNCH),
					mainOn(result, day, MealType.DINNER));
			assertThat(mains).hasSize(3);
			assertThat(mainOn(result, day, MealType.BREAKFAST)).isIn(2L, 3L);
		}
		assertThat(mainOn(result, 2, MealType.BREAKFAST)).isNotEqualTo(mainOn(result, 1, MealType.BREAKFAST));
	}

	@Test
	void 소비기한까지_매일_써야_다_쓰는_재료를_먼저_쓴다() {
		// 2인분 저녁만: 닭가슴살 400g(2끼)이 2일째까지라 1·2일째에 쓰고, 기한 넉넉한 돼지고기는 뒤로
		FridgeStock chicken = stock(4L, "닭가슴살", "400", IngredientUnit.G, IngredientCategoryCode.MEAT,
				START.plusDays(1));
		MealPlanMainAssignment.Result result = MealPlanMainAssignment.assign(
				schedule(4, EnumSet.of(MealType.DINNER)), List.of(pork("1000"), chicken), 2, MealPurpose.BALANCED);

		assertThat(mainOn(result, 1, MealType.DINNER)).isEqualTo(4L);
		assertThat(mainOn(result, 2, MealType.DINNER)).isEqualTo(4L);
		assertThat(mainOn(result, 3, MealType.DINNER)).isEqualTo(1L);
	}

	@Test
	void 같은_날_겹침보다_양을_판단할_수_없는_주재료를_먼저_써서_하루_내내_같은_주재료가_되지_않게_한다() {
		// 12-07 로컬 확인(tester04): 1인분 세 끼, 햄 200g(2끼)·국수 500g(5끼)·스팸 6개(개수라 양 판단 불가).
		// 겹침 허용이 스팸보다 먼저라 2일째가 국수만 세 번, 4일째가 스팸만 세 번이었다
		List<FridgeStock> fridge = List.of(
				stock(11L, "햄", "200", IngredientUnit.G, IngredientCategoryCode.MEAT, FAR),
				stock(12L, "국수", "500", IngredientUnit.G, IngredientCategoryCode.GRAIN, FAR),
				stock(13L, "스팸", "6", IngredientUnit.EA, IngredientCategoryCode.MEAT, FAR));
		MealPlanMainAssignment.Result result = MealPlanMainAssignment.assign(schedule(4, THREE_MEALS), fridge, 1, MealPurpose.BALANCED);

		assertThat(result.days()).isEqualTo(4);
		for (int day = 1; day <= 4; day++) {
			Set<Long> mains = new java.util.HashSet<>();
			for (MealType mealType : THREE_MEALS) {
				mains.add(mainOn(result, day, mealType));
			}
			assertThat(mains).as("%d일째 주재료 종류", day).hasSizeGreaterThan(1);
		}
	}

	@Test
	void 같은_이름_두_줄은_한_재료로_보고_기한이_식단보다_뒤인_큰_재료가_독점하지_않는다() {
		// 12-07 로컬 확인(tester23): 영수증으로 달걀이 10개·15개 두 줄이 되자, 1인분 점심·저녁 7일 14칸 중 9칸이 달걀이고
		// 같은 날 점심·저녁이 모두 달걀인 날이 생겼다(15개 줄은 기한이 식단 뒤인데 급한 재료로 뽑힘)
		List<FridgeStock> fridge = List.of(egg("10"), stock(6L, "달걀", "15", IngredientUnit.EA,
				IngredientCategoryCode.DAIRY_EGG, START.plusDays(10)), pork("600"), tofu("2"),
				stock(4L, "닭가슴살", "400", IngredientUnit.G, IngredientCategoryCode.MEAT, FAR),
				stock(7L, "고등어", "400", IngredientUnit.G, IngredientCategoryCode.SEAFOOD, FAR));
		MealPlanMainAssignment.Result result = MealPlanMainAssignment.assign(
				schedule(7, EnumSet.of(MealType.LUNCH, MealType.DINNER)), fridge, 1, MealPurpose.BALANCED);

		Map<Long, String> names = fridge.stream()
				.collect(Collectors.toMap(FridgeStock::ingredientId, FridgeStock::name));
		for (int day = 1; day <= 7; day++) {
			assertThat(names.get(mainOn(result, day, MealType.LUNCH)))
					.isNotEqualTo(names.get(mainOn(result, day, MealType.DINNER)));
		}
		Map<String, Long> uses = result.slots().values().stream()
				.collect(Collectors.groupingBy(assigned -> names.get(assigned.ingredientId()), Collectors.counting()));
		assertThat(uses).containsKeys("달걀", "돼지고기", "두부", "닭가슴살", "고등어");
		assertThat(uses.get("달걀")).isLessThanOrEqualTo(3);
	}

	@Test
	void 양을_판단할_수_없는_주재료의_끼니_수는_단위_종류와_인분으로_어림한다() {
		// PR #665 리뷰(A1): 수량의 정수 부분을 끼니 수로 써서 냉동만두 500g이 500끼, 두부 300g이 300끼였다
		FridgeStock dumplings = stock(21L, "냉동만두", "500", IngredientUnit.G, IngredientCategoryCode.PROCESSED, FAR);
		FridgeStock tofuGrams = stock(22L, "두부", "300", IngredientUnit.G, IngredientCategoryCode.BEAN_TOFU, FAR);
		FridgeStock drumsticks = stock(23L, "닭다리", "4", IngredientUnit.EA, IngredientCategoryCode.MEAT, FAR);
		FridgeStock quail = stock(24L, "메추리알", "30", IngredientUnit.EA, IngredientCategoryCode.DAIRY_EGG, FAR);
		FridgeStock porkPacks = stock(25L, "돼지고기", "2", IngredientUnit.PACK, IngredientCategoryCode.MEAT, FAR);
		FridgeStock oneDrumstick = stock(26L, "닭다리", "1", IngredientUnit.EA, IngredientCategoryCode.MEAT, FAR);
		FridgeStock kgDumplings = stock(27L, "냉동만두", "1.2", IngredientUnit.KG, IngredientCategoryCode.PROCESSED, FAR);

		assertThat(MealPlanMainAssignment.estimatedMeals(dumplings, 1)).isEqualTo(5);
		assertThat(MealPlanMainAssignment.estimatedMeals(dumplings, 2)).isEqualTo(2);
		assertThat(MealPlanMainAssignment.estimatedMeals(kgDumplings, 2)).isEqualTo(6);
		assertThat(MealPlanMainAssignment.estimatedMeals(tofuGrams, 1)).isEqualTo(3);
		assertThat(MealPlanMainAssignment.estimatedMeals(drumsticks, 2)).isEqualTo(2);
		assertThat(MealPlanMainAssignment.estimatedMeals(quail, 1)).isEqualTo(6);
		assertThat(MealPlanMainAssignment.estimatedMeals(quail, 2)).isEqualTo(3);
		assertThat(MealPlanMainAssignment.estimatedMeals(porkPacks, 3)).isEqualTo(2);
		assertThat(MealPlanMainAssignment.estimatedMeals(oneDrumstick, 4)).isEqualTo(1);

		// 냉동만두 500g뿐이면 1인분 저녁 7일 중 5일만 배정하고 6일째부터는 비운다(전에는 7일 모두 만두)
		MealPlanMainAssignment.Result result = MealPlanMainAssignment.assign(
				schedule(7, EnumSet.of(MealType.DINNER)), List.of(dumplings), 1, MealPurpose.BALANCED);
		assertThat(result.days()).isEqualTo(5);
		assertThat(mainOn(result, 6, MealType.DINNER)).isNull();
	}

	@Test
	void 무게_주재료는_남는_양을_칸마다_고르게_더_주고_1인분_150g까지만_준다() {
		// 2인분 저녁 3일: 돼지고기 800g → 최소 200g × 3 = 600g, 남는 200g을 3칸에 60g씩(10g 단위 내림) → 260g, 여분 20g
		MealPlanMainAssignment.Result result = MealPlanMainAssignment.assign(
				schedule(3, EnumSet.of(MealType.DINNER)), List.of(pork("800")), 2, MealPurpose.BALANCED);

		assertThat(result.slots().values()).allSatisfy(
				assigned -> assertThat(assigned.amount()).isEqualByComparingTo("260"));
		assertThat(result.spare().get(1L)).isEqualByComparingTo("20");

		// 돼지고기가 넉넉해도 1인분 150g(2인분 300g)까지만
		MealPlanMainAssignment.Result plenty = MealPlanMainAssignment.assign(
				schedule(2, EnumSet.of(MealType.DINNER)), List.of(pork("3000")), 2, MealPurpose.BALANCED);
		assertThat(plenty.slots().values()).allSatisfy(
				assigned -> assertThat(assigned.amount()).isEqualByComparingTo("300"));
		assertThat(plenty.spare().get(1L)).isEqualByComparingTo("2400");
	}

	@Test
	void 계란_두부는_최소량만_주고_남은_양은_곁재료_여분이다() {
		// 2인분 저녁 2일: 달걀 7개 → 칸마다 2개, 여분 3개(김치볶음밥에 달걀처럼 곁재료로 쓸 수 있음)
		MealPlanMainAssignment.Result result = MealPlanMainAssignment.assign(
				schedule(2, EnumSet.of(MealType.DINNER)), List.of(egg("7")), 2, MealPurpose.BALANCED);

		assertThat(result.slots().values()).allSatisfy(
				assigned -> assertThat(assigned.amount()).isEqualByComparingTo("2"));
		assertThat(result.spare().get(2L)).isEqualByComparingTo("3");
	}

	@Test
	void 양을_판단할_수_없는_주재료는_판단할_수_있는_주재료가_떨어진_칸에만_양_없이_쓴다() {
		// 닭다리 4개(개수라 고기 양을 판단할 수 없음): 끼니 수는 개수 ÷ 인분으로 어림(2인분 2끼). 돼지고기 400g(2인분 2끼)을 먼저 쓴다
		FridgeStock drumsticks = stock(5L, "닭다리", "4", IngredientUnit.EA, IngredientCategoryCode.MEAT, FAR);
		MealPlanMainAssignment.Result result = MealPlanMainAssignment.assign(
				schedule(4, EnumSet.of(MealType.DINNER)), List.of(drumsticks, pork("400")), 2, MealPurpose.BALANCED);

		assertThat(mainOn(result, 1, MealType.DINNER)).isEqualTo(1L);
		assertThat(mainOn(result, 2, MealType.DINNER)).isEqualTo(1L);
		assertThat(mainOn(result, 3, MealType.DINNER)).isEqualTo(5L);
		assertThat(result.slots().get(new MealSlotKey(START.plusDays(2), MealType.DINNER)).amount()).isNull();
		assertThat(result.spare()).doesNotContainKey(5L);
	}

	@Test
	void 배정량보다_많이_쓴_주재료_줄은_배정량으로_줄이고_적게_쓴_줄과_다른_재료는_그대로_둔다() {
		MealPlanMainAssignment.Result result = MealPlanMainAssignment.assign(
				schedule(2, EnumSet.of(MealType.DINNER)), List.of(tofu("1.2")), 2, MealPurpose.BALANCED);
		Map<Long, FridgeStock> fridge = Map.of(3L, tofu("1.2"), 9L, ONION);
		MealSlotKey first = new MealSlotKey(START, MealType.DINNER);

		List<SlotIngredient> limited = result.limitMain(first, List.of(
				new SlotIngredient(3L, "두부", new BigDecimal("0.7"), RecipeUnit.EA),
				new SlotIngredient(9L, "양파", new BigDecimal("0.6"), RecipeUnit.EA)), fridge);
		List<SlotIngredient> less = result.limitMain(first, List.of(
				new SlotIngredient(3L, "두부", new BigDecimal("0.5"), RecipeUnit.EA)), fridge);

		assertThat(limited.get(0).amount()).isEqualByComparingTo("0.6");
		assertThat(limited.get(1).amount()).isEqualByComparingTo("0.6");
		assertThat(less.get(0).amount()).isEqualByComparingTo("0.5");
		assertThat(MealPlanMainAssignment.Result.none().limitMain(first, limited, fridge)).isEqualTo(limited);
	}

	@Test
	void 양을_판단할_수_없는_주재료도_기한이_급하면_판단할_수_있는_주재료보다_먼저_쓴다() {
		FridgeStock porkBelly = stock(4L, "삼겹살", "1", IngredientUnit.PACK, IngredientCategoryCode.MEAT,
				START.plusDays(1));
		FridgeStock chicken = stock(5L, "닭가슴살", "1000", IngredientUnit.G, IngredientCategoryCode.MEAT, FAR);

		MealPlanMainAssignment.Result result = MealPlanMainAssignment.assign(schedule(3, Set.of(MealType.DINNER)),
				List.of(porkBelly, chicken), 1, MealPurpose.BALANCED);

		// 1일째는 하루 여유가 있어 급하지 않고, 기한 날인 2일째에 삼겹살을 쓴다
		assertThat(mainOn(result, 1, MealType.DINNER)).isEqualTo(5L);
		assertThat(mainOn(result, 2, MealType.DINNER)).isEqualTo(4L);
		assertThat(mainOn(result, 3, MealType.DINNER)).isEqualTo(5L);
	}

	@Test
	void 배정된_줄과_이름이_같은_다른_냉장고_줄로_쓴_주재료도_배정된_줄로_연결하고_배정량으로_줄인다() {
		// 영수증과 직접 등록으로 생긴 달걀 두 줄. 이 칸에는 id 2를 2개 배정했다
		FridgeStock eggA = egg("10");
		FridgeStock eggB = stock(6L, "달걀 ", "15", IngredientUnit.EA, IngredientCategoryCode.DAIRY_EGG,
				START.plusDays(3));
		Map<Long, FridgeStock> fridge = Map.of(2L, eggA, 6L, eggB, 9L, ONION);
		MealSlotKey key = new MealSlotKey(START, MealType.BREAKFAST);
		MealPlanMainAssignment.Result result = new MealPlanMainAssignment.Result(
				Map.of(key, new MealPlanMainAssignment.Assigned(2L, new BigDecimal("2"))), Map.of(), true);

		List<SlotIngredient> over = result.limitMain(key, List.of(
				new SlotIngredient(6L, "달걀", new BigDecimal("4"), RecipeUnit.EA),
				new SlotIngredient(9L, "양파", new BigDecimal("0.6"), RecipeUnit.EA)), fridge);
		List<SlotIngredient> within = result.limitMain(key, List.of(
				new SlotIngredient(6L, "달걀", new BigDecimal("1"), RecipeUnit.EA)), fridge);

		assertThat(over.get(0).fridgeIngredientId()).isEqualTo(2L);
		assertThat(over.get(0).amount()).isEqualByComparingTo("2");
		assertThat(over.get(1)).isEqualTo(new SlotIngredient(9L, "양파", new BigDecimal("0.6"), RecipeUnit.EA));
		assertThat(within.get(0).fridgeIngredientId()).isEqualTo(2L);
		assertThat(within.get(0).amount()).isEqualByComparingTo("1");
	}

	@Test
	void 다이어트와_절약은_남는_고기를_더_나누지_않고_곁재료_여분으로_둔다() {
		// 2인분 저녁 3일, 돼지고기 900g: 최소량 200g × 3칸 = 600g, 남는 300g
		MealSchedule dinners = schedule(3, Set.of(MealType.DINNER));

		MealPlanMainAssignment.Result balanced = MealPlanMainAssignment.assign(dinners, List.of(pork("900")), 2,
				MealPurpose.BALANCED);
		MealPlanMainAssignment.Result diet = MealPlanMainAssignment.assign(dinners, List.of(pork("900")), 2,
				MealPurpose.DIET);
		MealPlanMainAssignment.Result saving = MealPlanMainAssignment.assign(dinners, List.of(pork("900")), 2,
				MealPurpose.SAVING);

		assertThat(balanced.slots().values()).allSatisfy(a -> assertThat(a.amount()).isEqualByComparingTo("300"));
		assertThat(balanced.spare().get(1L)).isEqualByComparingTo("0");
		for (MealPlanMainAssignment.Result result : List.of(diet, saving)) {
			assertThat(result.slots()).hasSize(3);
			assertThat(result.slots().values()).allSatisfy(a -> assertThat(a.amount()).isEqualByComparingTo("200"));
			assertThat(result.spare().get(1L)).isEqualByComparingTo("300");
		}
	}
}
