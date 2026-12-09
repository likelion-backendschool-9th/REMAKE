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
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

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
import com.remake.mealplan.application.port.out.MealPlanAiBusyException;
import com.remake.mealplan.application.port.out.MealStepsAiPort.MealSteps;
import com.remake.mealplan.application.port.out.MealStepsAiPort.MealStepsRequest;
import com.remake.mealplan.application.port.out.MealStepsAiPort.Slot;
import com.remake.mealplan.domain.MealPlanIngredientNames;
import com.remake.mealplan.domain.MealPurpose;
import com.remake.mealplan.domain.MealType;
import com.remake.mealplan.domain.SlotIngredient;
import com.remake.recipe.domain.RecipeUnit;

import tools.jackson.databind.json.JsonMapper;

// 조리법 AI(MealStepsAiPort, #707)의 호출·클라이언트 선택·에러 변환. 생성(90초)·교체(25초) 클라이언트를 가짜 서버 둘로 나눠 본다.
class GeminiMealPlanAdapterMealStepsTest {

	private static final String BASE_URL = "http://gemini.test";
	private static final String ENDPOINT = BASE_URL + "/v1beta/models/test-model:generateContent";
	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final LocalDate START = LocalDate.of(2026, 3, 4);

	private MockRestServiceServer planServer;
	private MockRestServiceServer replaceServer;
	private GeminiMealPlanAdapter adapter;

	@BeforeEach
	void setUp() {
		adapter = adapterWithKey("test-key");
	}

	private GeminiMealPlanAdapter adapterWithKey(String apiKey) {
		RestClient.Builder planBuilder = RestClient.builder();
		planServer = MockRestServiceServer.bindTo(planBuilder).build();
		RestClient.Builder replaceBuilder = RestClient.builder();
		replaceServer = MockRestServiceServer.bindTo(replaceBuilder).build();
		return new GeminiMealPlanAdapter(planBuilder.baseUrl(BASE_URL).build(), replaceBuilder.baseUrl(BASE_URL).build(),
				new GeminiProperties(apiKey, "test-model", BASE_URL, Duration.ofSeconds(25)), JSON);
	}

	/** 칸 교체 요청: 셋째 날 점심(된장찌개) 하나. */
	private static MealStepsRequest slotRequest() {
		return new MealStepsRequest(MealPurpose.BALANCED, 1, START.plusDays(2), List.of(
				new Slot(START.plusDays(2), MealType.LUNCH, "된장찌개", 20, List.of(
						new SlotIngredient(12L, "두부", new BigDecimal("150"), RecipeUnit.G),
						new SlotIngredient(null, "애호박", new BigDecimal("0.3"), RecipeUnit.EA)))),
				List.of(), List.of("된장"), MealPlanIngredientNames.BASIC_SEASONINGS);
	}

	private static String geminiResponse(String json, String finishReason) {
		return JSON.writeValueAsString(Map.of("candidates", List.of(Map.of(
				"content", Map.of("role", "model", "parts", List.of(Map.of("text", json))),
				"finishReason", finishReason))));
	}

	private static final String PLAN_JSON = """
			{"slots": [
			  {"day": 1, "mealType": "DINNER",
			   "seasonings": [{"name": "고춧가루", "amount": 1, "unit": "TBSP"}, {"name": "소금", "amount": null, "unit": "PINCH"}],
			   "steps": ["김치를 한입 크기로 썬다.", "냄비에 돼지고기를 중불로 3분 볶는다.", "물 2컵을 붓고 10분 끓인다."],
			   "tips": "밥과 곁들여 먹는다."},
			  {"day": 2, "mealType": "BREAKFAST", "seasonings": [{"name": "참기름", "amount": 0.5, "unit": "TSP"}],
			   "steps": ["쌀을 씻어 불린다.", "물 3컵을 붓고 약불로 15분 끓인다.", "달걀을 풀어 넣는다."],
			   "tips": "식으면 되직해진다."}]}
			""";

	private static final String SLOT_JSON = """
			{"slots": [{"day": 1, "mealType": "LUNCH", "seasonings": [{"name": "된장", "amount": 1, "unit": "TBSP"}],
			  "steps": ["두부를 깍둑썬다.", "된장을 풀어 중불로 10분 끓인다.", "애호박을 넣고 3분 더 끓인다."],
			  "tips": "된장은 끓기 시작하면 푼다."}]}
			""";

	// ---- writePlan ----

	@Test
	void 지시문과_스키마의_양념은_요청의_쓸_수_있는_양념으로_만든다() {
		// 대두 알레르기: 간장·고추장·된장은 지시문 목록과 스키마 enum에 없다(#707 A1)
		String body = JSON.writeValueAsString(
				adapter.stepsRequestBody(MealStepsPromptTest.request(MealPurpose.BALANCED, MealStepsPromptTest.WITHOUT_SOY)));

		assertThat(body).contains("물과 기본 양념(소금·설탕·식용유·참기름·후추·고춧가루·식초·깨)뿐이다.",
				"\"enum\":" + JSON.writeValueAsString(MealStepsPromptTest.WITHOUT_SOY));
		assertThat(body).doesNotContain("\"고추장\"", "\"된장\"", "고추장·된장");
	}

	@Test
	void 생성은_90초_클라이언트로_조리법_지시문_데이터_스키마를_보내고_칸으로_읽는다() {
		planServer.expect(requestTo(ENDPOINT))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header("x-goog-api-key", "test-key"))
				.andExpect(content().string(allOf(
						containsString("\"responseMimeType\":\"application/json\""),
						containsString("\"responseSchema\""),
						containsString("\"temperature\":0.6"),
						containsString("너는 칸마다 조리 순서(steps), 팁(tips), 쓴 기본 양념의 양(seasonings)만 쓴다."),
						containsString("\\\"pantry\\\":[\\\"간장\\\",\\\"소금\\\"]"),
						containsString("\\\"amount\\\":\\\"0.6개\\\""),
						not(containsString("cookMinutes")),
						not(containsString("가벼운 식단")),
						not(containsString("test-key")))))
				.andRespond(withSuccess(geminiResponse(PLAN_JSON, "STOP"), MediaType.APPLICATION_JSON));

		List<MealSteps> slots = adapter.writePlan(MealStepsPromptTest.request(MealPurpose.BALANCED));

		planServer.verify();
		replaceServer.verify();
		assertThat(slots).extracting(MealSteps::date, MealSteps::mealType).containsExactly(
				tuple(START, MealType.DINNER), tuple(START.plusDays(1), MealType.BREAKFAST));
		MealSteps dinner = slots.getFirst();
		assertThat(dinner.steps()).hasSize(3);
		assertThat(dinner.tips()).isEqualTo("밥과 곁들여 먹는다.");
		assertThat(dinner.seasonings()).extracting(SlotIngredient::name, SlotIngredient::amount, SlotIngredient::unit)
				.containsExactly(tuple("고춧가루", new BigDecimal("1"), RecipeUnit.TBSP), tuple("소금", null, RecipeUnit.PINCH));
	}

	@Test
	void 가벼운_식단의_생성_지시문에는_13번이_붙는다() {
		planServer.expect(requestTo(ENDPOINT))
				.andExpect(content().string(containsString("13. 가벼운 식단이다.")))
				.andRespond(withSuccess(geminiResponse(PLAN_JSON, "STOP"), MediaType.APPLICATION_JSON));

		adapter.writePlan(MealStepsPromptTest.request(MealPurpose.DIET));

		planServer.verify();
	}

	@Test
	void 생성의_과부하_503과_분당_한도_초과_429는_서버_작업이_쉬며_다시_부르게_따로_던진다() {
		for (HttpStatus status : List.of(HttpStatus.SERVICE_UNAVAILABLE, HttpStatus.TOO_MANY_REQUESTS)) {
			planServer.reset();
			planServer.expect(requestTo(ENDPOINT)).andRespond(withStatus(status).body("{\"error\":{}}"));

			assertThatThrownBy(() -> adapter.writePlan(MealStepsPromptTest.request(MealPurpose.BALANCED))).as(status.name())
					.isInstanceOfSatisfying(MealPlanAiBusyException.class,
							e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_UPSTREAM_ERROR));
			planServer.verify();
		}
	}

	@Test
	void 생성의_시간_초과는_AI_TIMEOUT_JSON이_아니거나_끊긴_응답은_형식_오류다() {
		planServer.expect(requestTo(ENDPOINT)).andRespond(withException(new SocketTimeoutException("Read timed out")));
		assertPlanError(ErrorCode.AI_TIMEOUT);

		planServer.reset();
		planServer.expect(requestTo(ENDPOINT)).andRespond(withSuccess(
				geminiResponse("조리법을 쓸 수 없어요", "STOP"), MediaType.APPLICATION_JSON));
		assertPlanError(ErrorCode.AI_INVALID_RESPONSE);

		planServer.reset();
		planServer.expect(requestTo(ENDPOINT)).andRespond(withSuccess(
				geminiResponse("{\"slots\": [{\"day\": 1", "MAX_TOKENS"), MediaType.APPLICATION_JSON));
		assertPlanError(ErrorCode.AI_INVALID_RESPONSE);
	}

	@Test
	void API_키가_없으면_호출하지_않고_공급자_오류다() {
		GeminiMealPlanAdapter noKey = adapterWithKey("");

		assertThatThrownBy(() -> noKey.writePlan(MealStepsPromptTest.request(MealPurpose.BALANCED)))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_UPSTREAM_ERROR));
		assertThatThrownBy(() -> noKey.writeSlot(slotRequest()))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_UPSTREAM_ERROR));
		planServer.verify();
		replaceServer.verify();
	}

	// ---- writeSlot ----

	@Test
	void 칸_교체는_25초_클라이언트로_부르고_그_칸을_돌려준다() {
		replaceServer.expect(requestTo(ENDPOINT))
				.andExpect(content().string(allOf(
						containsString("\\\"day\\\":1"),
						containsString("\\\"title\\\":\\\"된장찌개\\\""),
						containsString("\\\"amount\\\":\\\"150g\\\""))))
				.andRespond(withSuccess(geminiResponse(SLOT_JSON, "STOP"), MediaType.APPLICATION_JSON));

		MealSteps slot = adapter.writeSlot(slotRequest());

		replaceServer.verify();
		planServer.verify();
		assertThat(slot.date()).isEqualTo(START.plusDays(2));
		assertThat(slot.mealType()).isEqualTo(MealType.LUNCH);
		assertThat(slot.tips()).isEqualTo("된장은 끓기 시작하면 푼다.");
		assertThat(slot.seasonings()).extracting(SlotIngredient::name).containsExactly("된장");
	}

	@Test
	void 칸_교체_응답에_다른_칸이_섞여_있어도_요청한_칸만_돌려준다() {
		replaceServer.expect(requestTo(ENDPOINT)).andRespond(withSuccess(geminiResponse("""
				{"slots": [{"day": 1, "mealType": "DINNER", "seasonings": [], "steps": ["다른 칸"], "tips": "x"},
				           {"day": 1, "mealType": "LUNCH", "seasonings": [], "steps": ["두부를 썬다."], "tips": "y"}]}
				""", "STOP"), MediaType.APPLICATION_JSON));

		MealSteps slot = adapter.writeSlot(slotRequest());

		assertThat(slot.steps()).containsExactly("두부를 썬다.");
	}

	@Test
	void 칸_교체_응답에_그_칸이_없으면_형식_오류다() {
		for (String json : List.of(
				"{\"slots\": []}",
				"{\"slots\": [{\"day\": 1, \"mealType\": \"DINNER\", \"seasonings\": [], \"steps\": [], \"tips\": \"t\"}]}",
				"{\"slots\": [{\"day\": 2, \"mealType\": \"LUNCH\", \"seasonings\": [], \"steps\": [], \"tips\": \"t\"}]}")) {
			replaceServer.reset();
			replaceServer.expect(requestTo(ENDPOINT))
					.andRespond(withSuccess(geminiResponse(json, "STOP"), MediaType.APPLICATION_JSON));

			assertThatThrownBy(() -> adapter.writeSlot(slotRequest())).as(json)
					.isInstanceOfSatisfying(BusinessException.class,
							e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_INVALID_RESPONSE));
		}
	}

	@Test
	void 칸_교체의_과부하_503과_분당_한도_초과_429는_쉬며_다시_부르지_않는_공급자_오류다() {
		for (HttpStatus status : List.of(HttpStatus.SERVICE_UNAVAILABLE, HttpStatus.TOO_MANY_REQUESTS)) {
			replaceServer.reset();
			replaceServer.expect(requestTo(ENDPOINT)).andRespond(withStatus(status).body("{\"error\":{}}"));

			assertThatThrownBy(() -> adapter.writeSlot(slotRequest())).as(status.name())
					.isInstanceOfSatisfying(BusinessException.class, e -> {
						assertThat(e).isNotInstanceOf(MealPlanAiBusyException.class);
						assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_UPSTREAM_ERROR);
					});
			replaceServer.verify();
		}
	}

	@Test
	void 칸_교체는_칸이_하나가_아니면_부르지_않는다() {
		assertThatThrownBy(() -> adapter.writeSlot(MealStepsPromptTest.request(MealPurpose.BALANCED)))
				.isInstanceOf(IllegalArgumentException.class);
		replaceServer.verify();
		planServer.verify();
	}

	private void assertPlanError(ErrorCode expected) {
		assertThatThrownBy(() -> adapter.writePlan(MealStepsPromptTest.request(MealPurpose.BALANCED)))
				.isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(expected));
		planServer.verify();
	}
}
