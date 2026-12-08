package com.remake.mealplan.adapter.out.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.remake.global.config.GeminiProperties;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.mealplan.application.port.out.GeneratedMealSlot;
import com.remake.mealplan.application.port.out.MealPlanAiBusyException;
import com.remake.mealplan.application.port.out.MealPlanAiRequest;
import com.remake.mealplan.domain.FridgeStock;
import com.remake.mealplan.domain.MealPlanMainAssignment;
import com.remake.mealplan.domain.MealPurpose;
import com.remake.mealplan.domain.MealSchedule;
import com.remake.mealplan.domain.MealSlotKey;
import com.remake.mealplan.domain.MealType;
import com.remake.mealplan.domain.ReferenceRecipe;
import com.remake.mealplan.domain.SlotIngredient;
import com.remake.recipe.domain.RecipeUnit;
import com.remake.user.domain.AllergenCode;

import tools.jackson.databind.json.JsonMapper;

// Spring 없이 가짜 Gemini 서버(MockRestServiceServer)로 요청 모양과 응답·에러 변환을 확인한다. 실제 API는 부르지 않는다.
class GeminiMealPlanAdapterTest {

	private static final String BASE_URL = "http://gemini.test";
	private static final String ENDPOINT = BASE_URL + "/v1beta/models/test-model:generateContent";
	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final LocalDate START = LocalDate.of(2026, 3, 4);

	private MockRestServiceServer server;
	private GeminiMealPlanAdapter adapter;

	@BeforeEach
	void setUp() {
		adapter = adapterWithKey("test-key");
	}

	private GeminiMealPlanAdapter adapterWithKey(String apiKey) {
		RestClient.Builder builder = RestClient.builder();
		server = MockRestServiceServer.bindTo(builder).build();
		RestClient restClient = builder.baseUrl(BASE_URL).build();
		return new GeminiMealPlanAdapter(restClient, restClient, restClient,
				new GeminiProperties(apiKey, "test-model", BASE_URL, Duration.ofSeconds(25)), JSON);
	}

	/** 재료 절약, 2인분, 2일 × 아침·저녁. 첫날 아침은 오늘 요리한 칸이라 남긴다. */
	private static MealPlanAiRequest request() {
		MealSchedule schedule = new MealSchedule(START, 2, Set.of(MealType.BREAKFAST, MealType.DINNER),
				Set.of(new MealSlotKey(START, MealType.BREAKFAST)));
		return withoutAssignment(MealPurpose.SAVING, 2, schedule, List.of(
				new FridgeStock(31L, "버섯", new BigDecimal("200"), IngredientUnit.G, START),
				new FridgeStock(33L, "돼지고기", new BigDecimal("300"), IngredientUnit.G, START.plusDays(7))),
				List.of(AllergenCode.SHRIMP));
	}

	/** 주재료 배정 없는 생성 요청(배정과 상관없는 지시문·데이터를 볼 때). */
	private static MealPlanAiRequest withoutAssignment(MealPurpose purpose, int servings, MealSchedule schedule,
			List<FridgeStock> ingredients, List<AllergenCode> excludedAllergenCodes) {
		return new MealPlanAiRequest(purpose, servings, schedule, ingredients, excludedAllergenCodes, List.of(),
				List.of(), List.of(), MealPlanMainAssignment.Result.none());
	}

	/** Gemini 응답 모양: candidates[0].content.parts[0].text 에 식단표 JSON 문자열 */
	private static String geminiResponse(String json, String finishReason) {
		return JSON.writeValueAsString(Map.of("candidates", List.of(Map.of(
				"content", Map.of("role", "model", "parts", List.of(Map.of("text", json))),
				"finishReason", finishReason))));
	}

	private static final String PLAN_JSON = """
			{"fridgePlan": [{"ingredientId": 31, "uses": [{"day": 1, "mealType": "DINNER", "amount": 200}], "total": 200}],
			 "slots": [
			  {"day": 1, "mealType": "DINNER", "title": "버섯 돼지고기 볶음", "cookMinutes": 20, "tips": null,
			   "ingredients": [
			     {"fridgeIngredientId": 31, "name": "버섯", "amount": 200, "unit": "G"},
			     {"fridgeIngredientId": 33, "name": "돼지고기", "amount": 150.12345, "unit": "g"},
			     {"fridgeIngredientId": null, "name": "후추", "amount": 3, "unit": "TO_TASTE"},
			     {"fridgeIngredientId": null, "name": "간장", "amount": 1, "unit": "SPOON"}],
			   "steps": ["버섯을 썬다.", "돼지고기와 볶는다."]},
			  {"day": 2, "mealType": "BREAKFAST", "title": "돼지고기 죽", "cookMinutes": 15,
			   "ingredients": [{"fridgeIngredientId": 33, "name": "돼지고기", "amount": 100, "unit": "G"}],
			   "steps": ["끓인다."]}]}
			""";

	@Test
	void 식단표_JSON을_칸으로_읽고_day를_날짜로_바꾼다() {
		server.expect(requestTo(ENDPOINT))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header("x-goog-api-key", "test-key"))
				.andRespond(withSuccess(geminiResponse(PLAN_JSON, "STOP"), MediaType.APPLICATION_JSON));

		List<GeneratedMealSlot> slots = adapter.generate(request());

		server.verify();
		assertThat(slots).extracting(GeneratedMealSlot::key).containsExactly(
				new MealSlotKey(START, MealType.DINNER), new MealSlotKey(START.plusDays(1), MealType.BREAKFAST));
		GeneratedMealSlot dinner = slots.getFirst();
		assertThat(dinner.title()).isEqualTo("버섯 돼지고기 볶음");
		assertThat(dinner.cookMinutes()).isEqualTo(20);
		assertThat(dinner.tips()).isNull();
		assertThat(dinner.steps()).containsExactly("버섯을 썬다.", "돼지고기와 볶는다.");
		// 없는 단위(SPOON) 줄은 빼고, 소문자 단위는 맞추고, 양은 소수 셋째 자리로, "약간"은 양을 비운다
		assertThat(dinner.ingredients()).extracting(ingredient -> ingredient.name()).containsExactly("버섯", "돼지고기", "후추");
		assertThat(dinner.ingredients().get(1).unit()).isEqualTo(RecipeUnit.G);
		assertThat(dinner.ingredients().get(1).amount()).isEqualByComparingTo("150.123");
		assertThat(dinner.ingredients().get(2).amount()).isNull();
	}

	@Test
	void 못_만듦으로_보낸_칸은_레시피_없이_skipped로_읽는다() {
		List<GeneratedMealSlot> slots = adapter.parse("""
				{"slots": [{"day": 2, "mealType": "BREAKFAST", "skipped": true, "title": "", "cookMinutes": 0,
				            "ingredients": [], "steps": []}]}
				""", START);

		assertThat(slots).singleElement().satisfies(slot -> {
			assertThat(slot.skipped()).isTrue();
			assertThat(slot.key()).isEqualTo(new MealSlotKey(START.plusDays(1), MealType.BREAKFAST));
			assertThat(slot.ingredients()).isEmpty();
		});
	}

	@Test
	void 냉장고_재료_양이_0이면_칸을_못_만듦으로_바꾸고_냉장고에_없는_재료_양_0은_그_줄만_뺀다() {
		List<GeneratedMealSlot> slots = adapter.parse("""
				{"slots": [
				  {"day": 1, "mealType": "LUNCH", "skipped": false, "title": "양배추볶음밥", "cookMinutes": 15,
				   "ingredients": [{"fridgeIngredientId": 31, "name": "양배추", "amount": 0, "unit": "EA"},
				                   {"fridgeIngredientId": null, "name": "쌀", "amount": 1, "unit": "CUP"}],
				   "steps": ["볶는다."]},
				  {"day": 1, "mealType": "DINNER", "skipped": false, "title": "버섯볶음", "cookMinutes": 10,
				   "ingredients": [{"fridgeIngredientId": 31, "name": "버섯", "amount": 100, "unit": "G"},
				                   {"fridgeIngredientId": null, "name": "후추", "amount": 0, "unit": "G"}],
				   "steps": ["볶는다."]}]}
				""", START);

		assertThat(slots.get(0).skipped()).isTrue();
		assertThat(slots.get(1).skipped()).isFalse();
		assertThat(slots.get(1).ingredients()).extracting(ingredient -> ingredient.name()).containsExactly("버섯");
	}

	@Test
	void 재료의_카테고리_코드를_읽고_없는_코드는_줄은_남기고_카테고리만_비운다() {
		List<GeneratedMealSlot> slots = adapter.parse("""
				{"slots": [{"day": 1, "mealType": "DINNER", "skipped": false, "title": "버섯볶음", "cookMinutes": 10,
				  "ingredients": [{"fridgeIngredientId": 31, "name": "버섯", "amount": 100, "unit": "G", "categoryCode": null},
				                  {"fridgeIngredientId": null, "name": "굴소스", "amount": 1, "unit": "TBSP",
				                   "categoryCode": " seasoning "},
				                  {"fridgeIngredientId": null, "name": "쪽파", "amount": 10, "unit": "G",
				                   "categoryCode": "HERB"}],
				  "steps": ["볶는다."]}]}
				""", START);

		assertThat(slots.getFirst().ingredients())
				.extracting(SlotIngredient::name, SlotIngredient::categoryCode)
				.containsExactly(tuple("버섯", null), tuple("굴소스", IngredientCategoryCode.SEASONING),
						tuple("쪽파", null));
	}

	@Test
	void 지시문과_응답_스키마에_냉장고에_없는_재료의_카테고리_규칙이_있고_냉장고_재료_카테고리는_보내지_않는다() {
		assertThat(MealPlanPrompt.systemInstruction(MealPurpose.BALANCED))
				.contains("categoryCode를 다음 코드 중 하나로 고른다", "DAIRY_EGG", "애매하면 ETC");
		assertThat(GeminiMealPlanAdapter.RESPONSE_SCHEMA.toString()).contains("categoryCode");
		MealSchedule schedule = new MealSchedule(START, 1, Set.of(MealType.DINNER), Set.of());
		MealPlanAiRequest withCategory = withoutAssignment(MealPurpose.BALANCED, 1, schedule, List.of(
				new FridgeStock(31L, "버섯", new BigDecimal("200"), IngredientUnit.G, START,
						IngredientCategoryCode.VEGETABLE)), List.of());

		assertThat(GeminiMealPlanAdapter.promptData(withCategory, false).toString())
				.doesNotContain("categoryCode", "VEGETABLE");
	}

	@Test
	void 보내는_데이터는_채울_칸과_며칠째까지_쓸_수_있는지와_제외_재료_코드와_이름이다() {
		Map<String, Object> data = GeminiMealPlanAdapter.promptData(request(), false);

		assertThat(data).containsEntry("purpose", "SAVING").containsEntry("servings", 2)
				.containsEntry("excludedAllergenCodes", List.of("SHRIMP"))
				.containsEntry("excludedIngredientNames", List.of("새우", "대하", "쉬림프", "크릴", "해물", "해산물"));
		// 남기는 칸(첫날 아침)은 빼고, 시작일이 1일째
		assertThat(data.get("slots")).isEqualTo(List.of(
				Map.of("day", 1L, "date", "2026-03-04", "mealType", "DINNER"),
				Map.of("day", 2L, "date", "2026-03-05", "mealType", "BREAKFAST"),
				Map.of("day", 2L, "date", "2026-03-05", "mealType", "DINNER")));
		// 소비기한은 날짜 대신 며칠째까지(기한 = 시작일이면 1, 7일 뒤면 8).
		// 주재료 최소량을 정할 수 있는 재료(고기)만 2인분 한 끼 주재료 양(100G × 2)과 그 양으로 만들 수 있는 끼니 수(300 ÷ 200 = 1)가 붙는다
		assertThat(data.get("fridgeIngredients")).isEqualTo(List.of(
				Map.of("ingredientId", 31L, "name", "버섯", "amount", new BigDecimal("200"), "unit", "G",
						"usableUntilDay", 1L),
				Map.of("ingredientId", 33L, "name", "돼지고기", "amount", new BigDecimal("300"), "unit", "G",
						"usableUntilDay", 8L, "mainAmountPerMeal", new BigDecimal("200"), "mainMealsPossible", 1)));
	}

	@Test
	void 주재료_배정이_있으면_칸마다_주재료와_양을_붙이고_못_채우는_칸은_noMainLeft_주재료에는_남은_양을_붙인다() {
		// D4: 2인분 저녁 3일, 돼지고기 500g → 2끼(칸마다 200g + 남는 100g을 50g씩 = 250g, 여분 0), 3일째는 주재료가 없다
		MealSchedule schedule = new MealSchedule(LocalDate.of(2026, 3, 4), 3, Set.of(MealType.DINNER), Set.of());
		FridgeStock pork = new FridgeStock(51L, "돼지고기", new BigDecimal("500"), IngredientUnit.G,
				LocalDate.of(2026, 3, 20), IngredientCategoryCode.MEAT);
		FridgeStock onion = new FridgeStock(52L, "양파", new BigDecimal("3"), IngredientUnit.EA,
				LocalDate.of(2026, 3, 20), IngredientCategoryCode.VEGETABLE);
		MealPlanMainAssignment.Result assignment = MealPlanMainAssignment.assign(schedule, List.of(pork, onion), 2, MealPurpose.BALANCED);
		MealPlanAiRequest request = new MealPlanAiRequest(MealPurpose.BALANCED, 2, schedule, List.of(pork, onion),
				List.of(), List.of(), List.of(), List.of(), assignment);

		Map<String, Object> data = GeminiMealPlanAdapter.promptData(request, false);
		Map<String, Object> withoutAssignment = GeminiMealPlanAdapter.promptData(withoutAssignment(
				MealPurpose.BALANCED, 2, schedule, List.of(pork, onion), List.of()), false);

		assertThat(data.get("slots")).isEqualTo(List.of(
				Map.of("day", 1L, "date", "2026-03-04", "mealType", "DINNER", "mainIngredientId", 51L, "mainAmount",
						new BigDecimal("250")),
				Map.of("day", 2L, "date", "2026-03-05", "mealType", "DINNER", "mainIngredientId", 51L, "mainAmount",
						new BigDecimal("250")),
				Map.of("day", 3L, "date", "2026-03-06", "mealType", "DINNER", "noMainLeft", true)));
		@SuppressWarnings("unchecked")
		List<Map<String, Object>> fridgeItems = (List<Map<String, Object>>) data.get("fridgeIngredients");
		assertThat(fridgeItems.get(0)).containsEntry("spareAmount", new BigDecimal("0"));
		assertThat(fridgeItems.get(1)).doesNotContainKey("spareAmount");
		assertThat(withoutAssignment.get("slots").toString()).doesNotContain("mainIngredientId", "noMainLeft");
		assertThat(MealPlanPrompt.systemInstruction(MealPurpose.BALANCED)).contains(
				"slots의 칸에 mainIngredientId가 있으면", "spareAmount가 있으면", "noMainLeft가 true인 칸은");
	}

	@Test
	void 첫날부터_주재료가_모자라면_양을_판단할_수_없는_주재료뿐이어도_모든_칸에_noMainLeft를_붙인다() {
		// PR #665 리뷰(A9): 돼지고기 1팩(1끼로 봄)만 있고 세 끼를 고르면 첫날을 못 채운다. 달걀 2개(2인분 1끼)만 있을 때와 같게 한다
		MealSchedule schedule = new MealSchedule(LocalDate.of(2026, 3, 4), 2, EnumSet.allOf(MealType.class), Set.of());
		FridgeStock porkPack = new FridgeStock(61L, "돼지고기", new BigDecimal("1"), IngredientUnit.PACK,
				LocalDate.of(2026, 3, 20), IngredientCategoryCode.MEAT);
		FridgeStock eggs = new FridgeStock(62L, "달걀", new BigDecimal("2"), IngredientUnit.EA,
				LocalDate.of(2026, 3, 20), IngredientCategoryCode.DAIRY_EGG);

		for (FridgeStock only : List.of(porkPack, eggs)) {
			MealPlanMainAssignment.Result assignment = MealPlanMainAssignment.assign(schedule, List.of(only), 2,
					MealPurpose.BALANCED);
			Map<String, Object> data = GeminiMealPlanAdapter.promptData(new MealPlanAiRequest(MealPurpose.BALANCED, 2,
					schedule, List.of(only), List.of(), List.of(), List.of(), List.of(), assignment), false);

			assertThat(assignment.slots()).isEmpty();
			@SuppressWarnings("unchecked")
			List<Map<String, Object>> slots = (List<Map<String, Object>>) data.get("slots");
			assertThat(slots).hasSize(6).allSatisfy(slot -> assertThat(slot).containsEntry("noMainLeft", true));
		}
	}

	@Test
	void 채소에는_인분만큼의_한_끼_곁재료_양과_그_양으로_쓸_수_있는_끼니_수가_붙는다() {
		// 12-04 E3: 3인분에 대파 1단씩 써서 곁재료가 먼저 떨어지던 것. 대파 1인분 0.1단 × 3 = 0.3단, 3단 ÷ 0.3 = 10끼
		MealSchedule schedule = new MealSchedule(LocalDate.of(2026, 3, 4), 1, Set.of(MealType.DINNER), Set.of());
		FridgeStock greenOnion = new FridgeStock(41L, "대파", new BigDecimal("3"), IngredientUnit.BUNCH,
				LocalDate.of(2026, 3, 20), IngredientCategoryCode.VEGETABLE);
		MealPlanAiRequest request = withoutAssignment(MealPurpose.BALANCED, 3, schedule, List.of(greenOnion),
				List.of());

		Map<String, Object> data = GeminiMealPlanAdapter.promptData(request, false);

		assertThat(data.get("fridgeIngredients")).isEqualTo(List.of(
				Map.of("ingredientId", 41L, "name", "대파", "amount", new BigDecimal("3"), "unit", "BUNCH",
						"usableUntilDay", 17L, "sideAmountPerMeal", new BigDecimal("0.3"), "sideMealsPossible", 10)));
	}

	@Test
	void 요청에는_JSON_응답_스키마와_고른_목적의_지시만_담고_키와_기한_날짜는_넣지_않는다() {
		server.expect(requestTo(ENDPOINT))
				.andExpect(content().string(allOf(
						containsString("\"responseMimeType\":\"application/json\""),
						containsString("\"responseSchema\""),
						containsString("\"propertyOrdering\":[\"menuPlan\",\"fridgePlan\",\"slots\"]"),
						containsString("장보기를 줄이는 식단"),
						containsString("끼니당 1가지 안, 식단표 전체에서 4종류 안"),
						not(containsString("가벼운 식단")),
						containsString("usableUntilDay"),
						containsString("SHRIMP"),
						not(containsString("2026-03-11")),
						not(containsString("test-key")))))
				.andRespond(withSuccess(geminiResponse(PLAN_JSON, "STOP"), MediaType.APPLICATION_JSON));

		adapter.generate(request());

		server.verify();
	}

	@Test
	void 지시문에는_고른_목적_블록_하나만_들어간다() {
		for (MealPurpose purpose : MealPurpose.values()) {
			String instruction = MealPlanPrompt.systemInstruction(purpose);
			assertThat(instruction).contains(MealPlanPrompt.purposeBlock(purpose));
			Arrays.stream(MealPurpose.values()).filter(other -> other != purpose).forEach(other -> assertThat(instruction)
					.doesNotContain(MealPlanPrompt.purposeBlock(other).lines().findFirst().orElseThrow()));
			assertThat(instruction).contains("excludedAllergenCodes", "excludedIngredientNames", "TO_TASTE", "조리 15분 안", "steps는 3~6개",
					"unit과 같은 단위", "menuPlan → fridgePlan → slots", "mainIngredient", "fridgeIngredientIds", "1일째 칸부터", "비현실적으로 줄이지 않는다", "\"쌀\"");
		}
	}

	@Test
	void 가벼운_식단은_밥_양을_간편은_공통_기준보다_좁은_시간_단계_재료_수를_쓴다() {
		// D7: 간편 20분·5단계·6가지는 모든 목적이 이미 지켜 차이가 없었다. 쌀 양은 2번 규칙보다 목적이 먼저다
		assertThat(MealPlanPrompt.purposeBlock(MealPurpose.DIET)).contains("밥은 1인분 쌀 50G");
		assertThat(MealPlanPrompt.purposeBlock(MealPurpose.SIMPLE)).contains("조리 15분 안, 단계 4개 안, 재료 4가지 안");
		// 쌀은 냉장고 KG와 같은 무게 단위로(한 공기 = 생쌀 80g). 컵으로 쓰면 장바구니에 "쌀 200ml"로 담겼다
		assertThat(MealPlanPrompt.systemInstruction(MealPurpose.DIET)).contains(
				"1인분 쌀 80G = 밥 한 공기, 4번 목적에서 따로 정하면 그 양", "CUP·ML로 쓰지 않는다", "\"쌀 160G\"")
				.doesNotContain("0.5CUP", "쌀 1CUP");
	}

	@Test
	void 지시문에는_조리_단계를_불_세기와_시간과_양까지_구체적으로_쓰라는_규칙이_들어간다() {
		for (MealPurpose purpose : MealPurpose.values()) {
			assertThat(MealPlanPrompt.systemInstruction(purpose)).contains("모양이나 크기를", "불 세기(약불·중불·센불)와 시간, 익은 정도",
					"steps에서 양은 양념과 물에만 쓰고", "큰술·작은술·컵·꼬집·약간·g·ml로만", "양 없이 이름만 쓴다", "소금의 unit은 PINCH나 TSP만", "단계에 쓴 시간의 합은 cookMinutes를 넘지 않게");
		}
	}

	@Test
	void 지시문에는_끼니_완성도와_사야_할_재료_한도와_1인분_기준량이_들어간다() {
		String instruction = MealPlanPrompt.systemInstruction(MealPurpose.BALANCED);

		assertThat(instruction).contains("냉장고 재료를 되도록 2~3가지", "하나씩만 나눠 주지 않는다",
				"끼니당 2가지 안, 식단표 전체에서 8종류 안", "사야 할 재료로도 다시 쓰지 않는다",
				"모든 칸(아침 포함)은", "서로 다른 재료를 반드시 3가지 이상", "대파 0.2BUNCH, 마늘 2EA", "1인분 기준량",
				"한 칸에 양을 몰아넣지 않는다", "밥과 곁들여 먹으라고",
				"remainingAfter가 0보다 작아지는 칸에는 그 재료를 쓰지 않는다", "고기·생선은 1인분 150G를 넘기지 않는다");
		assertThat(GeminiMealPlanAdapter.RESPONSE_SCHEMA.toString()).contains("stock", "remainingAfter");
		for (MealPurpose purpose : MealPurpose.values()) {
			assertThat(MealPlanPrompt.systemInstruction(purpose)).doesNotContain("%d", "%s");
		}
	}

	@Test
	void 메뉴_목록에는_간_맞추는_양념을_1개_이상_먼저_적고_지시문은_단계에_간하는_과정을_쓰게_한다() {
		// 12-07 로컬 확인: 식용유 하나로 끝나고 간을 하지 않는 칸이 무작위 냉장고에서 44%
		String schema = JSON.writeValueAsString(GeminiMealPlanAdapter.RESPONSE_SCHEMA);

		assertThat(schema).contains("\"staple\",\"coreIngredients\",\"seasonings\",\"fridgeIngredientIds\"",
				"\"seasonings\":{");
		assertThat(schema.substring(schema.indexOf("\"seasonings\":{"))).startsWith("\"seasonings\":{")
				.contains("\"minItems\":1");
		assertThat(MealPlanPrompt.systemInstruction(MealPurpose.BALANCED)).contains(
				"간을 맞추는 양념(소금·간장·된장·고추장·굴소스·고춧가루 등)을 1가지 이상 menuPlan의 seasonings에 먼저 적고",
				"steps에 간하는 과정", "기름은 간이 아니라");
	}

	@Test
	void 메뉴_목록에는_쌀_면_빵을_적는_칸이_재료_목록보다_먼저_있고_지시문은_쌀을_재료_목록에_넣지_않게_한다() {
		// 12-07 정밀 분석: coreIngredients에 쌀을 넣어 3개를 채우면 서버가 세지 않아 그 칸이 못 만든 칸이 됐다
		String schema = JSON.writeValueAsString(GeminiMealPlanAdapter.RESPONSE_SCHEMA);

		assertThat(schema).contains(
				"\"propertyOrdering\":[\"day\",\"mealType\",\"title\",\"mainIngredient\",\"staple\",\"coreIngredients\"",
				"\"enum\":[\"쌀\",\"면\",\"빵\",\"없음\"]");
		assertThat(MealPlanPrompt.systemInstruction(MealPurpose.BALANCED)).contains(
				"쌀·밥·면·빵은 menuPlan의 staple에 적고 coreIngredients에는 넣지 않는다",
				"돼지고기덮밥 = staple 쌀, coreIngredients 돼지고기 + 양파 + 대파");
	}

	@Test
	void 지시문은_주재료를_인분만큼_쓰고_모자라면_양을_줄이지_않고_다른_재료나_빈_칸으로_가게_한다() {
		String instruction = MealPlanPrompt.systemInstruction(MealPurpose.BALANCED);
		String materialRules = instruction.substring(instruction.indexOf("2. 재료 규칙"), instruction.indexOf("3. 끼니별 규칙"));

		assertThat(materialRules).contains("1인분 최소량 × servings 이상", "고기·생선 100G, 계란 1EA, 두부 0.3EA, 김치 100G, 면 100G",
				"mainAmountPerMeal 이상", "mainMealsPossible 이하", "돼지고기를 주재료로 쓰는 칸은 2개까지", "양을 줄이지 말고",
				"skipped=true로 보낸다", "servings인분보다 적은 양으로 만들지 않는다");
		assertThat(instruction).doesNotContain("0.5~2배");
		assertThat(MealPlanPrompt.replaceInstruction(MealPurpose.BALANCED)).contains("1인분 최소량 × servings 이상");
	}

	@Test
	void 지시문의_예시와_목적_문구는_주재료_규칙과_어긋나지_않는다() {
		// PR #580 리뷰: 주재료 없는 감자국 예시, 고단백의 "채소로 칸을 만들고 skipped로 보내지 않는다", 면 요리 재료 수
		String materialRules = MealPlanPrompt.systemInstruction(MealPurpose.BALANCED);
		assertThat(materialRules).contains("두부감자국 = 두부(FRIDGE)", "면 말고 재료가 3가지 더",
				"유제품과 냉동야채·즉석밥·통조림옥수수는 주재료가 아니다").doesNotContain("감자국 = 감자(FRIDGE)");
		assertThat(MealPlanPrompt.systemInstruction(MealPurpose.HIGH_PROTEIN))
				.contains("채소만으로 칸을 만들지 않고").doesNotContain("skipped로 보내지 않는다");
	}

	@Test
	void 과부하_503은_따로_구분하고_오류_코드는_공급자_오류다() {
		server.expect(requestTo(ENDPOINT)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE)
				.body("{\"error\":{\"status\":\"UNAVAILABLE\"}}"));

		assertThatThrownBy(() -> adapter.generate(request()))
				.isInstanceOfSatisfying(MealPlanAiBusyException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_UPSTREAM_ERROR));
		server.verify();
	}

	@Test
	void 분당_한도_초과_429도_과부하로_구분하고_오류_코드는_공급자_오류다() {
		server.expect(requestTo(ENDPOINT)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
				.body("{\"error\":{\"status\":\"RESOURCE_EXHAUSTED\"}}"));

		assertThatThrownBy(() -> adapter.generate(request()))
				.isInstanceOfSatisfying(MealPlanAiBusyException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_UPSTREAM_ERROR));
		server.verify();
	}

	@Test
	void 짧은_식단표_다시_만들기는_과부하_503도_쉬며_다시_부르지_않는_공급자_오류다() {
		server.expect(requestTo(ENDPOINT)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE)
				.body("{\"error\":{\"status\":\"UNAVAILABLE\"}}"));

		assertThatThrownBy(() -> adapter.generateOnce(request()))
				.isInstanceOfSatisfying(BusinessException.class, e -> {
					assertThat(e).isNotInstanceOf(MealPlanAiBusyException.class);
					assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_UPSTREAM_ERROR);
				});
		server.verify();
	}

	@Test
	void 공급자_서버_오류는_공급자_오류이고_원래_문구를_내보내지_않는다() {
		server.expect(requestTo(ENDPOINT)).andRespond(withServerError().body("internal provider detail"));

		assertThatThrownBy(() -> adapter.generate(request()))
				.isInstanceOfSatisfying(BusinessException.class, e -> {
					assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_UPSTREAM_ERROR);
					assertThat(e.getMessage()).doesNotContain("internal provider detail");
				});
	}

	@Test
	void 시간_초과는_AI_TIMEOUT이다() {
		server.expect(requestTo(ENDPOINT)).andRespond(withException(new SocketTimeoutException("Read timed out")));

		assertError(ErrorCode.AI_TIMEOUT);
	}

	@Test
	void 응답이_길이_제한으로_끊기면_형식_오류다() {
		server.expect(requestTo(ENDPOINT)).andRespond(withSuccess(
				geminiResponse("{\"slots\": [{\"day\": 1", "MAX_TOKENS"), MediaType.APPLICATION_JSON));

		assertError(ErrorCode.AI_INVALID_RESPONSE);
	}

	@Test
	void JSON이_아닌_응답은_형식_오류다() {
		server.expect(requestTo(ENDPOINT)).andRespond(withSuccess(
				geminiResponse("식단표를 만들 수 없어요", "STOP"), MediaType.APPLICATION_JSON));

		assertError(ErrorCode.AI_INVALID_RESPONSE);
	}

	@Test
	void 칸_목록이_없거나_칸_모양이_틀리면_형식_오류다() {
		for (String json : List.of(
				"{\"title\": \"한 끼\"}",
				"{\"slots\": [{\"day\": 1, \"mealType\": \"BRUNCH\", \"title\": \"a\", \"cookMinutes\": 5, \"ingredients\": [], \"steps\": []}]}",
				"{\"slots\": [{\"day\": \"1일\", \"mealType\": \"DINNER\", \"title\": \"a\", \"cookMinutes\": 5, \"ingredients\": [], \"steps\": []}]}",
				"{\"slots\": [{\"day\": 1, \"mealType\": \"DINNER\", \"title\": \"a\", \"cookMinutes\": \"5분\", \"ingredients\": [], \"steps\": []}]}",
				"{\"slots\": [{\"day\": 1, \"mealType\": \"DINNER\", \"title\": \"a\", \"cookMinutes\": 5, \"ingredients\": [{\"name\": \" \", \"amount\": 1, \"unit\": \"G\"}], \"steps\": []}]}")) {
			assertThatThrownBy(() -> adapter.parse(json, START)).as(json)
					.isInstanceOfSatisfying(BusinessException.class,
							e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_INVALID_RESPONSE));
		}
	}

	@Test
	void API_키가_없으면_호출하지_않고_공급자_오류다() {
		GeminiMealPlanAdapter noKey = adapterWithKey("");

		assertThatThrownBy(() -> noKey.generate(request()))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_UPSTREAM_ERROR));
		server.verify();
	}

	// ---- 칸 교체(API 42) ----

	/** 균형, 1인분, 그 칸(3월 6일 점심) 하나. 버섯은 3일 뒤까지. */
	private static MealPlanAiRequest replaceRequest() {
		LocalDate slotDate = START.plusDays(2);
		MealSchedule schedule = new MealSchedule(slotDate, 1, Set.of(MealType.LUNCH), Set.of());
		return new MealPlanAiRequest(MealPurpose.BALANCED, 1, schedule,
				List.of(new FridgeStock(31L, "버섯", new BigDecimal("200"), IngredientUnit.G, slotDate.plusDays(3))),
				List.of(), List.of("김치볶음밥", "계란국"), List.of(31L));
	}

	@Test
	void 칸_교체는_교체_규칙을_붙인_지시문과_피할_요리_이름을_보낸다() {
		server.expect(requestTo(ENDPOINT))
				.andExpect(content().string(allOf(
						containsString("7. 레시피 교체"),
						containsString("균형 잡힌 한국 가정식"),
						containsString("avoidTitles"),
						containsString("김치볶음밥"))))
				.andRespond(withSuccess(geminiResponse("""
						{"slots": [{"day": 1, "mealType": "LUNCH", "skipped": false, "title": "버섯덮밥", "cookMinutes": 15,
						  "ingredients": [{"fridgeIngredientId": 31, "name": "버섯", "amount": 100, "unit": "G"}],
						  "steps": ["버섯을 썬다", "볶는다", "밥에 올린다"]}]}""", "STOP"), MediaType.APPLICATION_JSON));

		List<GeneratedMealSlot> slots = adapter.replace(replaceRequest());

		assertThat(slots).singleElement().satisfies(slot -> {
			assertThat(slot.date()).isEqualTo(START.plusDays(2));
			assertThat(slot.mealType()).isEqualTo(MealType.LUNCH);
			assertThat(slot.title()).isEqualTo("버섯덮밥");
		});
		server.verify();
	}

	@Test
	void 칸_교체_데이터는_그_칸_날짜가_1일째다() {
		Map<String, Object> data = GeminiMealPlanAdapter.promptData(replaceRequest(), true);

		assertThat(data).containsEntry("avoidTitles", List.of("김치볶음밥", "계란국"))
				.containsEntry("avoidMainIngredientIds", List.of(31L));
		assertThat(data.get("slots")).isEqualTo(List.of(Map.of("day", 1L, "date", "2026-03-06", "mealType", "LUNCH")));
		assertThat(data.get("fridgeIngredients")).isEqualTo(List.of(
				Map.of("ingredientId", 31L, "name", "버섯", "amount", new BigDecimal("200"), "unit", "G",
						"usableUntilDay", 4L)));
	}

	@Test
	void 참고_레시피가_있으면_제목과_재료_이름만_데이터에_넣고_제목이_빠진_것은_재료만_넣고_없으면_키를_넣지_않는다() {
		MealPlanAiRequest base = request();
		MealPlanAiRequest withReferences = new MealPlanAiRequest(base.purpose(), base.servings(), base.schedule(),
				base.ingredients(), base.excludedAllergenCodes(), List.of(), List.of(),
				List.of(new ReferenceRecipe("버섯 돼지고기 덮밥", List.of("돼지고기", "버섯", "간장")),
						new ReferenceRecipe(null, List.of("김치", "돼지고기"))),
				MealPlanMainAssignment.Result.none());

		assertThat(GeminiMealPlanAdapter.promptData(withReferences, false).get("referenceRecipes")).isEqualTo(List.of(
				Map.of("title", "버섯 돼지고기 덮밥", "ingredients", List.of("돼지고기", "버섯", "간장")),
				Map.of("ingredients", List.of("김치", "돼지고기"))));
		assertThat(GeminiMealPlanAdapter.promptData(base, false)).doesNotContainKey("referenceRecipes");
		assertThat(GeminiMealPlanAdapter.promptData(replaceRequest(), true)).doesNotContainKey("referenceRecipes");
		assertThat(MealPlanPrompt.systemInstruction(MealPurpose.BALANCED)).contains("referenceRecipes");
	}

	@Test
	void 생성_요청에는_교체_규칙과_피할_요리_이름이_없다() {
		assertThat(GeminiMealPlanAdapter.promptData(request(), false)).doesNotContainKeys("avoidTitles",
				"avoidMainIngredientIds");
		for (MealPurpose purpose : MealPurpose.values()) {
			assertThat(MealPlanPrompt.systemInstruction(purpose)).doesNotContain("레시피 교체", "avoidTitles",
					"avoidMainIngredientIds");
			assertThat(MealPlanPrompt.replaceInstruction(purpose))
					.startsWith(MealPlanPrompt.systemInstruction(purpose))
					.contains("avoidTitles", "avoidMainIngredientIds");
		}
	}

	@Test
	void 칸_교체의_과부하_503은_쉬며_다시_부르지_않는_공급자_오류다() {
		server.expect(requestTo(ENDPOINT)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE)
				.body("{\"error\":{\"status\":\"UNAVAILABLE\"}}"));

		assertThatThrownBy(() -> adapter.replace(replaceRequest()))
				.isInstanceOfSatisfying(BusinessException.class, e -> {
					assertThat(e).isNotInstanceOf(MealPlanAiBusyException.class);
					assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_UPSTREAM_ERROR);
				});
		server.verify();
	}

	@Test
	void 칸_교체의_분당_한도_초과_429는_쉬며_다시_부르지_않는_공급자_오류다() {
		server.expect(requestTo(ENDPOINT)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
				.body("{\"error\":{\"status\":\"RESOURCE_EXHAUSTED\"}}"));

		assertThatThrownBy(() -> adapter.replace(replaceRequest()))
				.isInstanceOfSatisfying(BusinessException.class, e -> {
					assertThat(e).isNotInstanceOf(MealPlanAiBusyException.class);
					assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_UPSTREAM_ERROR);
				});
		server.verify();
	}

	@Test
	void 칸_교체의_시간_초과는_AI_TIMEOUT이다() {
		server.expect(requestTo(ENDPOINT)).andRespond(withException(new SocketTimeoutException("Read timed out")));

		assertThatThrownBy(() -> adapter.replace(replaceRequest()))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_TIMEOUT));
		server.verify();
	}

	private void assertError(ErrorCode expected) {
		assertThatThrownBy(() -> adapter.generate(request()))
				.isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(expected));
		server.verify();
	}
}
