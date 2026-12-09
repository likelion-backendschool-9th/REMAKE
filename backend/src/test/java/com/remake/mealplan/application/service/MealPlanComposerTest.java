package com.remake.mealplan.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.remake.ingredient.application.port.in.GetIngredientVolumeWeightUseCase;
import com.remake.ingredient.application.port.in.ResolveIngredientUnitUseCase;
import com.remake.ingredient.application.port.in.ResolveIngredientUnitUseCase.UnitLookup;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.ResolvedIngredientUnit;
import com.remake.mealplan.application.port.out.GeneratedMealSlot;
import com.remake.mealplan.application.port.out.LoadMealPlanCombinationRulesPort;
import com.remake.mealplan.application.port.out.LoadMealPlanDishesPort;
import com.remake.mealplan.application.port.out.MealStepsAiPort.MealSteps;
import com.remake.mealplan.application.port.out.MealStepsAiPort.MealStepsRequest;
import com.remake.mealplan.application.service.MealPlanComposer.Assembled;
import com.remake.mealplan.application.service.MealPlanComposer.Kit;
import com.remake.mealplan.domain.AllergenIngredients;
import com.remake.mealplan.domain.FridgeStock;
import com.remake.mealplan.domain.MealPlanCombinationRules;
import com.remake.mealplan.domain.MealPlanDish;
import com.remake.mealplan.domain.MealPlanDishSelector.KnownMeal;
import com.remake.mealplan.domain.MealPlanDishSelector.Request;
import com.remake.mealplan.domain.MealPlanDishSelector.Selected;
import com.remake.mealplan.domain.MealPlanIngredientNames;
import com.remake.mealplan.domain.MealPlanSlot;
import com.remake.mealplan.domain.MealPurpose;
import com.remake.mealplan.domain.MealSchedule;
import com.remake.mealplan.domain.MealSlotKey;
import com.remake.mealplan.domain.MealType;
import com.remake.mealplan.domain.SlotIngredient;
import com.remake.mealplan.domain.StockLedger;
import com.remake.recipe.application.port.in.GetRecipeIngredientsUseCase;
import com.remake.recipe.application.port.in.GetRecipeListItemsUseCase;
import com.remake.recipe.application.port.in.RecipeIngredientLine;
import com.remake.recipe.application.port.in.RecipeListItem;
import com.remake.recipe.domain.RecipeUnit;
import com.remake.share.application.port.in.GetReferenceSharedRecipesUseCase;
import com.remake.user.domain.AllergenCode;

class MealPlanComposerTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 9);

	private static final MealPlanDish JEYUK = MealPlanDish.catalog("E1-1", "제육볶음", "M01", 20,
			Set.of(MealType.LUNCH, MealType.DINNER), List.of("돼지고기", "간장"), List.of("양파"), true, 1, "E1");
	private static final MealPlanDish NAENGMYEON = MealPlanDish.catalog("E9-1", "물냉면", "N05", 15,
			Set.of(MealType.LUNCH), List.of("냉면"), List.of("오이"), false, 1, "E9");

	private final ResolveIngredientUnitUseCase unitUseCase = mock(ResolveIngredientUnitUseCase.class);
	private final GetRecipeListItemsUseCase listItemsUseCase = mock(GetRecipeListItemsUseCase.class);
	private final GetRecipeIngredientsUseCase ingredientsUseCase = mock(GetRecipeIngredientsUseCase.class);
	private final GetIngredientVolumeWeightUseCase volumeWeightUseCase = mock(GetIngredientVolumeWeightUseCase.class);
	private final LoadMealPlanCombinationRulesPort rulesPort = MealPlanComposerTest::rules;
	private final LoadMealPlanDishesPort dishesPort = new LoadMealPlanDishesPort() {

		@Override
		public List<MealPlanDish> load() {
			return List.of(JEYUK, NAENGMYEON);
		}

		@Override
		public Map<String, IngredientCategoryCode> ingredientCategories() {
			return Map.of("냉면", IngredientCategoryCode.GRAIN);
		}
	};
	private final MealPlanComposer composer = new MealPlanComposer(dishesPort, rulesPort,
			new MealPlanDishCandidates(dishesPort, mock(GetReferenceSharedRecipesUseCase.class), rulesPort, false),
			new MealPlanPurchaseUnitsResolver(unitUseCase), listItemsUseCase, ingredientsUseCase,
			volumeWeightUseCase);

	private static MealPlanCombinationRules rules() {
		Map<String, IngredientCategoryCode> catalog = new LinkedHashMap<>();
		catalog.put("돼지고기", IngredientCategoryCode.MEAT);
		catalog.put("양파", IngredientCategoryCode.VEGETABLE);
		catalog.put("오이", IngredientCategoryCode.VEGETABLE);
		catalog.put("간장", IngredientCategoryCode.SEASONING);
		return new MealPlanCombinationRules(catalog, Map.of(), Map.of(), Map.of(), Set.of());
	}

	private static FridgeStock stock(long id, String name, String amount, IngredientUnit unit,
			IngredientCategoryCode category) {
		return new FridgeStock(id, name, new BigDecimal(amount), unit, TODAY.plusDays(10), category);
	}

	private static final List<FridgeStock> FRIDGE = List.of(
			stock(1L, "돼지고기", "1000", IngredientUnit.G, IngredientCategoryCode.MEAT),
			stock(2L, "진간장", "500", IngredientUnit.ML, IngredientCategoryCode.SEASONING),
			stock(3L, "참기름", "300", IngredientUnit.ML, IngredientCategoryCode.SEASONING));

	private Kit kitWithUnits() {
		given(unitUseCase.resolveUnits(anyList())).willAnswer(invocation -> {
			List<UnitLookup> lookups = invocation.getArgument(0);
			return lookups.stream().map(lookup -> ResolvedIngredientUnit.fromCatalog(
					lookup.name().equals("양파") || lookup.name().equals("냉면") ? IngredientUnit.EA : IngredientUnit.G))
					.toList();
		});
		return composer.prepare(FRIDGE);
	}

	private static Request request(AllergenCode... allergens) {
		return new Request(MealPurpose.BALANCED, 2, AllergenIngredients.of(List.of(allergens)), List.of(), Set.of(),
				1L);
	}

	private static List<Selected> selectLunch(Kit kit) {
		StockLedger ledger = StockLedger.of(FRIDGE, List.of(), TODAY);
		return kit.selector().selectPlan(new MealSchedule(TODAY, 1, Set.of(MealType.LUNCH), Set.of()), ledger,
				request()).selected();
	}

	private static MealSteps steps(LocalDate date, MealType mealType, List<String> steps, SlotIngredient... seasonings) {
		return new MealSteps(date, mealType, "밥과 곁들인다.", steps, List.of(seasonings));
	}

	@Test
	void 고르기_준비는_사전_밖_재료도_요리_목록_카테고리_표로_살_재료_단위를_한_번에_정한다() {
		Kit kit = kitWithUnits();

		@SuppressWarnings("unchecked")
		ArgumentCaptor<List<UnitLookup>> lookups = ArgumentCaptor.forClass(List.class);
		verify(unitUseCase).resolveUnits(lookups.capture());
		assertThat(lookups.getValue()).contains(new UnitLookup("냉면", IngredientCategoryCode.GRAIN),
				new UnitLookup("양파", IngredientCategoryCode.VEGETABLE));
		assertThat(kit.candidates()).isEqualTo(2);
		assertThat(kit.names().categoryOf("냉면")).contains(IngredientCategoryCode.GRAIN);
	}

	@Test
	void 이미_정해진_칸은_레시피_제목과_재료_이름으로_읽고_레시피가_없으면_뺀다() {
		MealPlanSlot cooked = MealPlanSlot.restore(10L, 1L, TODAY, MealType.BREAKFAST, 100L, null);
		MealPlanSlot missing = MealPlanSlot.restore(11L, 1L, TODAY, MealType.LUNCH, 101L, null);
		given(listItemsUseCase.getListItems(eq(7L), any()))
				.willReturn(Map.of(100L, new RecipeListItem(100L, "계란말이", "계란 외 1", 1, false)));
		given(ingredientsUseCase.getIngredients(eq(7L), any())).willReturn(Map.of(100L, List.of(
				new RecipeIngredientLine(5L, "계란", new BigDecimal("2"), RecipeUnit.EA),
				new RecipeIngredientLine(null, "대파", null, RecipeUnit.TO_TASTE))));

		List<KnownMeal> known = composer.knownMeals(7L, List.of(cooked, missing));

		assertThat(known).containsExactly(new KnownMeal(TODAY, MealType.BREAKFAST, "계란말이", List.of("계란", "대파")));
	}

	@Test
	void 조리법_요청은_요리_이름_조리_시간_재료와_알레르기_말_냉장고_기본_양념을_보낸다() {
		Kit kit = kitWithUnits();
		List<Selected> selected = selectLunch(kit);

		MealStepsRequest request = MealPlanComposer.stepsRequest(kit, MealPurpose.BALANCED, 2, TODAY, selected,
				AllergenIngredients.of(List.of(AllergenCode.SHRIMP)), FRIDGE);

		assertThat(request.slots()).singleElement().satisfies(slot -> {
			assertThat(slot.title()).isEqualTo("제육볶음");
			assertThat(slot.minutes()).isEqualTo(20);
			assertThat(slot.ingredients()).extracting(SlotIngredient::name).containsExactly("돼지고기", "간장", "양파");
		});
		assertThat(request.avoid()).contains("새우");
		assertThat(request.pantry()).containsExactly("간장", "참기름");
		// 새우는 기본 양념에 걸리지 않아 11가지 모두 쓸 수 있다
		assertThat(request.seasonings()).isEqualTo(MealPlanIngredientNames.BASIC_SEASONINGS);
		MealStepsRequest dinnerOnly = MealPlanComposer.only(request, Set.of(new MealSlotKey(TODAY, MealType.DINNER)));
		assertThat(dinnerOnly.slots()).isEmpty();
		assertThat(dinnerOnly.seasonings()).isEqualTo(request.seasonings());
	}

	@Test
	void 레시피_저장_한도를_넘는_단계_팁_양념_양이면_빠진_칸으로_보고_경계값은_쓴다() {
		Kit kit = kitWithUnits();
		MealStepsRequest request = MealPlanComposer.stepsRequest(kit, MealPurpose.BALANCED, 2, TODAY,
				selectLunch(kit), AllergenIngredients.of(List.of()), FRIDGE);
		AllergenIngredients none = AllergenIngredients.of(List.of());
		String limit = "가".repeat(1000);
		String over = "가".repeat(1001);
		SlotIngredient maxAmount = new SlotIngredient(null, "소금", new BigDecimal("9999999.999"), RecipeUnit.TSP);
		SlotIngredient overAmount = new SlotIngredient(null, "소금", new BigDecimal("10000000"), RecipeUnit.TSP);

		// 단계 1000자·팁 1000자·양 정수 7자리까지는 쓴다(Recipe·recipe_ingredients 한도, #707 A3)
		assertThat(MealPlanComposer.usableSteps(request, List.of(new MealSteps(TODAY, MealType.LUNCH, limit,
				List.of(limit), List.of(maxAmount))), none)).hasSize(1);
		// 하나라도 넘으면 빠진 칸(저장할 때 IllegalArgumentException이 나기 전에 다시 부르기를 탄다)
		assertThat(MealPlanComposer.usableSteps(request,
				List.of(steps(TODAY, MealType.LUNCH, List.of("볶는다.", over))), none)).isEmpty();
		assertThat(MealPlanComposer.usableSteps(request, List.of(new MealSteps(TODAY, MealType.LUNCH, over,
				List.of("볶는다."), List.of())), none)).isEmpty();
		assertThat(MealPlanComposer.usableSteps(request,
				List.of(steps(TODAY, MealType.LUNCH, List.of("볶는다."), overAmount)), none)).isEmpty();
		// 앞뒤 공백은 저장할 때 지우므로 세지 않는다
		assertThat(MealPlanComposer.usableSteps(request,
				List.of(steps(TODAY, MealType.LUNCH, List.of(" " + limit + " "))), none)).hasSize(1);
	}

	@Test
	void 응답은_요청한_칸만_쓸_수_있는_첫_응답을_쓰고_단계가_없거나_알레르기_양념_줄을_쓰면_빠진_칸으로_본다() {
		Kit kit = kitWithUnits();
		MealStepsRequest request = MealPlanComposer.stepsRequest(kit, MealPurpose.BALANCED, 2, TODAY,
				selectLunch(kit), AllergenIngredients.of(List.of()), FRIDGE);
		MealSteps good = steps(TODAY, MealType.LUNCH, List.of("고기를 볶는다."));
		MealSteps duplicate = steps(TODAY, MealType.LUNCH, List.of("다른 답"));
		MealSteps other = steps(TODAY, MealType.DINNER, List.of("요청 안 한 칸"));

		assertThat(MealPlanComposer.usableSteps(request, List.of(good, duplicate, other),
				AllergenIngredients.of(List.of()))).containsOnly(Map.entry(new MealSlotKey(TODAY, MealType.LUNCH), good));
		// 같은 칸의 앞 응답이 버려지면(단계 없음) 뒤의 쓸 수 있는 응답을 쓴다
		MealSteps empty = steps(TODAY, MealType.LUNCH, List.of());
		assertThat(MealPlanComposer.usableSteps(request, List.of(empty, good), AllergenIngredients.of(List.of())))
				.containsOnly(Map.entry(new MealSlotKey(TODAY, MealType.LUNCH), good));
		assertThat(MealPlanComposer.usableSteps(request, List.of(steps(TODAY, MealType.LUNCH, List.of())),
				AllergenIngredients.of(List.of()))).isEmpty();
		// 대두 알레르기: 양념 줄의 간장은 빠진 칸으로 본다
		AllergenIngredients soy = AllergenIngredients.of(List.of(AllergenCode.SOYBEAN));
		assertThat(MealPlanComposer.usableSteps(request, List.of(steps(TODAY, MealType.LUNCH, List.of("볶는다."),
				new SlotIngredient(null, "간장", BigDecimal.ONE, RecipeUnit.TBSP))), soy)).isEmpty();
		assertThat(MealPlanComposer.usableSteps(request,
				List.of(steps(TODAY, MealType.LUNCH, List.of("소금으로 간한다."))), soy)).hasSize(1);
		// 단계·팁 문장에 걸리는 양념 이름이 나와도 칸은 쓴다(로그만). "간장 없이"도 글자로는 같아서 버리면 생성 전체가 실패할 수 있다(#707 A1)
		assertThat(MealPlanComposer.usableSteps(request,
				List.of(steps(TODAY, MealType.LUNCH, List.of("간장 없이 소금으로 간한다."))), soy)).hasSize(1);
	}

	@Test
	void 칸_조립은_요리_이름과_조리_시간을_쓰고_AI_양념을_장부에_붙인다() {
		Kit kit = kitWithUnits();
		List<Selected> selected = selectLunch(kit);
		StockLedger afterSelect = kit.selector().selectPlan(new MealSchedule(TODAY, 1, Set.of(MealType.LUNCH), Set.of()),
				StockLedger.of(FRIDGE, List.of(), TODAY), request()).ledger();
		MealSteps written = steps(TODAY, MealType.LUNCH, List.of("고기를 볶는다.", "간장으로 간한다."),
				new SlotIngredient(null, "간장", new BigDecimal("2"), RecipeUnit.TBSP));

		Assembled assembled = MealPlanComposer.assemble(kit, selected,
				Map.of(new MealSlotKey(TODAY, MealType.LUNCH), written), afterSelect, AllergenIngredients.of(List.of()));

		GeneratedMealSlot slot = assembled.slots().getFirst();
		assertThat(slot.title()).isEqualTo("제육볶음");
		assertThat(slot.cookMinutes()).isEqualTo(20);
		assertThat(slot.tips()).isEqualTo("밥과 곁들인다.");
		assertThat(slot.steps()).containsExactly("고기를 볶는다.", "간장으로 간한다.");
		assertThat(slot.ingredients()).filteredOn(i -> i.name().equals("간장")).singleElement().satisfies(i -> {
			assertThat(i.fridgeIngredientId()).isEqualTo(2L);
			assertThat(i.amount()).isEqualByComparingTo("2");
		});
		// 양파는 냉장고에 없어 살 재료(2인분 0.6개) 한 줄
		assertThat(MealPlanComposer.shortageCount(assembled.slots())).isEqualTo(1);
		assertThat(assembled.ledger().available()).filteredOn(s -> s.ingredientId() == 2L).singleElement()
				.satisfies(s -> assertThat(s.amount()).isEqualByComparingTo("470"));
		assertThatThrownBy(() -> MealPlanComposer.assemble(kit, selected, Map.of(), afterSelect,
				AllergenIngredients.of(List.of())))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void 장바구니로_갈_부피_단위_줄은_사전_단위가_g이면_장부와_같은_환산값으로_g으로_바꾼다() {
		given(volumeWeightUseCase.findGramsPerMl(anyCollection())).willReturn(Map.of("고춧가루", new BigDecimal("0.5")));
		// 이 테스트 사전에 없는 양념은 재료 영역에 하나씩 다시 묻는다(실제 사전에서 된장·고춧가루는 g)
		given(unitUseCase.resolveUnit(any(), any())).willAnswer(invocation ->
				"양파".equals(invocation.getArgument(0)) ? IngredientUnit.EA : IngredientUnit.G);
		Kit kit = kitWithUnits();
		UnaryOperator<SlotIngredient> toCart = kit.cartLine();

		// 된장(사전 g, 환산표 값 없음) 1큰술 → 근사값 1.15 → 17.25g
		SlotIngredient soybeanPaste = toCart.apply(new SlotIngredient(null, "된장", BigDecimal.ONE, RecipeUnit.TBSP,
				IngredientCategoryCode.SEASONING));
		assertThat(soybeanPaste.amount()).isEqualByComparingTo("17.25");
		assertThat(soybeanPaste.unit()).isEqualTo(RecipeUnit.G);
		// 고춧가루는 환산표 값(0.5)이 먼저: 2작은술 = 10ml → 5g
		assertThat(toCart.apply(new SlotIngredient(null, "고춧가루", new BigDecimal("2"), RecipeUnit.TSP,
				IngredientCategoryCode.SEASONING)).amount()).isEqualByComparingTo("5");
		// 바꾸지 않음: 사전 단위가 g이 아닌 것(양파 EA), 냉장고에 붙은 줄, 꼬집, g/ml을 모르는 것
		SlotIngredient onion = new SlotIngredient(null, "양파", new BigDecimal("15"), RecipeUnit.ML,
				IngredientCategoryCode.VEGETABLE);
		SlotIngredient linked = new SlotIngredient(3L, "된장", BigDecimal.ONE, RecipeUnit.TBSP,
				IngredientCategoryCode.SEASONING);
		SlotIngredient pinch = new SlotIngredient(null, "된장", null, RecipeUnit.PINCH, IngredientCategoryCode.SEASONING);
		SlotIngredient oysterSauce = new SlotIngredient(null, "굴소스", BigDecimal.ONE, RecipeUnit.TBSP,
				IngredientCategoryCode.SEASONING);
		assertThat(List.of(onion, linked, pinch, oysterSauce)).allSatisfy(line -> assertThat(toCart.apply(line))
				.isEqualTo(line));
	}

	@Test
	void 알레르기에_걸리는_양념은_pantry에서_뺀다() {
		Kit kit = kitWithUnits();

		MealStepsRequest request = MealPlanComposer.stepsRequest(kit, MealPurpose.BALANCED, 2, TODAY, selectLunch(kit),
				AllergenIngredients.of(List.of(AllergenCode.SOYBEAN)), FRIDGE);

		// 냉장고 진간장(→ 간장)은 대두에 걸려 pantry에서 빠지고 avoid에만 들어간다(#707 A3)
		assertThat(request.pantry()).containsExactly("참기름");
		assertThat(request.avoid()).contains("간장");
		// 쓸 수 있는 양념(지시문 목록·스키마 enum)에서도 간장·고추장·된장을 뺀다(#707 A1)
		assertThat(request.seasonings()).containsExactly("소금", "설탕", "식용유", "참기름", "후추", "고춧가루", "식초", "깨");
	}
}
