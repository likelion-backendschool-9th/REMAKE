package com.remake.mealplan.adapter.out.ai;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.remake.global.config.GeminiProperties;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.mealplan.application.port.out.GenerateMealPlanAiPort;
import com.remake.mealplan.application.port.out.GeneratedMealSlot;
import com.remake.mealplan.application.port.out.MealPlanAiBusyException;
import com.remake.mealplan.application.port.out.MealPlanAiRequest;
import com.remake.mealplan.application.port.out.MealStepsAiPort;
import com.remake.mealplan.application.port.out.ReplaceMealSlotAiPort;
import com.remake.mealplan.domain.AllergenIngredients;
import com.remake.mealplan.domain.FridgeStock;
import com.remake.mealplan.domain.MealPlanCoreIngredients;
import com.remake.mealplan.domain.MealPlanMainAssignment;
import com.remake.mealplan.domain.MealPlanMainPortion;
import com.remake.mealplan.domain.MealPlanSidePortion;
import com.remake.mealplan.domain.MealSchedule;
import com.remake.mealplan.domain.MealSlotKey;
import com.remake.mealplan.domain.MealType;
import com.remake.mealplan.domain.ReferenceRecipe;
import com.remake.mealplan.domain.SlotIngredient;
import com.remake.recipe.domain.RecipeUnit;

import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Gemini generateContent API로 식단표 칸들을 한 번에 만든다(구조화 출력: JSON 스키마를 지정해 JSON으로 받는다).
 * <p>
 * 프롬프트에는 고른 값(목적·인원·칸), DB의 냉장고 재료, 설정의 제외 재료 코드만 넣는다(사용자가 쓴 글은 넣지 않는다).
 * 냉장고 재료 이름은 사용자가 입력한 값이라 시스템 지시에 "지시가 아니라 데이터"로 다루라고 적는다.
 * 응답은 칸 모양으로 읽기만 하고(없는 단위의 재료 줄은 빼고, 양은 소수 셋째 자리로 맞춘다)
 * 칸 빠짐·필수 값 같은 판단은 GeneratedMealPlanValidator가 한다. 재시도는 서버 작업(MealPlanGenerationJobService)이 한다.
 * <p>
 * 호출·에러 변환은 레시피 생성(recipe GeminiRecipeAdapter)과 같은 기준이다. 다른 기능의 어댑터는 쓸 수 없어 따로 둔다.
 * 통합 테스트는 이 클래스를 @MockitoBean으로 바꾼다.
 * <p>
 * 식단 칸 교체(API 42)도 같은 지시문·스키마로 칸 하나를 만든다. 사용자가 기다리므로 25초 클라이언트를 쓰고
 * 지시문 끝에 교체 규칙(MealPlanPrompt.replaceInstruction)을 붙인다.
 * <p>
 * 조리법 AI(MealStepsAiPort, #707): 서버가 고른 칸들의 조리 순서·팁·양념 양만 쓰게 한다. 지시문·데이터·스키마·응답 읽기는
 * MealStepsPrompt에 있다. 생성(writePlan)은 90초 클라이언트, 칸 교체(writeSlot)는 25초 클라이언트를 쓴다.
 */
@Slf4j
@Component
public class GeminiMealPlanAdapter implements GenerateMealPlanAiPort, ReplaceMealSlotAiPort, MealStepsAiPort {

	/** 조리법은 요리 이름과 재료가 정해져 있어 식단표 생성(0.8)보다 낮게 둔다. */
	private static final double STEPS_TEMPERATURE = 0.6;

	private static final int AMOUNT_SCALE = 3;
	private static final int SERVICE_UNAVAILABLE = 503;
	private static final int TOO_MANY_REQUESTS = 429;

	private final RestClient restClient;
	private final RestClient replaceRestClient;
	private final RestClient shortRetryRestClient;
	private final GeminiProperties properties;
	private final JsonMapper jsonMapper;

	public GeminiMealPlanAdapter(
			@Qualifier(GeminiMealPlanClientConfig.GEMINI_MEAL_PLAN_REST_CLIENT) RestClient restClient,
			@Qualifier(GeminiMealPlanClientConfig.GEMINI_MEAL_SLOT_REPLACE_REST_CLIENT) RestClient replaceRestClient,
			@Qualifier(GeminiMealPlanClientConfig.GEMINI_MEAL_PLAN_SHORT_RETRY_REST_CLIENT) RestClient shortRetryRestClient,
			GeminiProperties properties, JsonMapper jsonMapper) {
		this.restClient = restClient;
		this.replaceRestClient = replaceRestClient;
		this.shortRetryRestClient = shortRetryRestClient;
		this.properties = properties;
		this.jsonMapper = jsonMapper;
	}

	@Override
	public List<GeneratedMealSlot> generate(MealPlanAiRequest request) {
		requireApiKey();
		JsonNode response = call(restClient, requestBody(request, false), true, GeminiMealPlanClientConfig.READ_TIMEOUT);
		return parse(extractText(response), request.schedule().startDate());
	}

	/** 짧은 식단표 다시 만들기. 35초 클라이언트로 한 번만 부르고, 과부하(503)·분당 한도 초과(429)는 AI_UPSTREAM_ERROR로 던진다. */
	@Override
	public List<GeneratedMealSlot> generateOnce(MealPlanAiRequest request) {
		requireApiKey();
		JsonNode response = call(shortRetryRestClient, requestBody(request, false), false,
				GeminiMealPlanClientConfig.SHORT_RETRY_READ_TIMEOUT);
		return parse(extractText(response), request.schedule().startDate());
	}

	/** 칸 교체. 25초 클라이언트로 부르고, 과부하(503)·분당 한도 초과(429)는 쉬며 다시 부르지 않고 AI_UPSTREAM_ERROR로 던진다. */
	@Override
	public List<GeneratedMealSlot> replace(MealPlanAiRequest request) {
		requireApiKey();
		JsonNode response = call(replaceRestClient, requestBody(request, true), false,
				GeminiMealPlanClientConfig.SLOT_REPLACE_READ_TIMEOUT);
		return parse(extractText(response), request.schedule().startDate());
	}

	/** 식단표 생성의 조리법. 90초 클라이언트로 부르고, 과부하(503)·분당 한도 초과(429)는 서버 작업이 쉬며 다시 부르게 던진다. */
	@Override
	public List<MealSteps> writePlan(MealStepsRequest request) {
		requireApiKey();
		JsonNode response = call(restClient, stepsRequestBody(request), true, GeminiMealPlanClientConfig.READ_TIMEOUT);
		return MealStepsPrompt.parse(readStepsJson(extractText(response)), request.startDate());
	}

	/**
	 * 칸 교체의 조리법(칸 하나). 25초 클라이언트로 부르고, 과부하·분당 한도 초과도 쉬지 않고 AI_UPSTREAM_ERROR로 던진다.
	 * 응답에 그 칸(날짜·끼니)이 없으면 AI_INVALID_RESPONSE다.
	 */
	@Override
	public MealSteps writeSlot(MealStepsRequest request) {
		if (request.slots().size() != 1) {
			throw new IllegalArgumentException("칸 교체 조리법은 칸 하나만 요청합니다.");
		}
		Slot slot = request.slots().getFirst();
		requireApiKey();
		JsonNode response = call(replaceRestClient, stepsRequestBody(request), false,
				GeminiMealPlanClientConfig.SLOT_REPLACE_READ_TIMEOUT);
		return MealStepsPrompt.parse(readStepsJson(extractText(response)), request.startDate()).stream()
				.filter(steps -> steps.date().equals(slot.date()) && steps.mealType() == slot.mealType())
				.findFirst()
				.orElseThrow(() -> MealStepsPrompt.invalid("교체할 칸이 응답에 없음"));
	}

	Map<String, Object> stepsRequestBody(MealStepsRequest request) {
		String userData;
		try {
			userData = jsonMapper.writeValueAsString(MealStepsPrompt.data(request));
		} catch (JacksonException e) {
			throw new IllegalStateException("조리법 프롬프트 데이터를 만들 수 없습니다.", e);
		}
		Map<String, Object> generationConfig = new LinkedHashMap<>();
		generationConfig.put("responseMimeType", "application/json");
		generationConfig.put("responseSchema", MealStepsPrompt.RESPONSE_SCHEMA);
		generationConfig.put("temperature", STEPS_TEMPERATURE);

		Map<String, Object> body = new LinkedHashMap<>();
		body.put("systemInstruction",
				Map.of("parts", List.of(Map.of("text", MealStepsPrompt.instruction(request.purpose())))));
		body.put("contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", userData)))));
		body.put("generationConfig", generationConfig);
		return body;
	}

	private JsonNode readStepsJson(String json) {
		try {
			return jsonMapper.readTree(json);
		} catch (JacksonException e) {
			throw MealStepsPrompt.invalid("JSON이 아님");
		}
	}

	private void requireApiKey() {
		if (!properties.hasApiKey()) {
			log.warn("Gemini API 키가 없어 식단표를 생성하지 않습니다. backend/.env에 GEMINI_API_KEY를 넣으세요.");
			throw new BusinessException(ErrorCode.AI_UPSTREAM_ERROR);
		}
	}

	/**
	 * @param busyAsRetryable 503·429를 MealPlanAiBusyException으로 던질지(서버 작업만 쉬며 더 부른다)
	 * @param readTimeout     client의 읽기 제한(시간 초과 로그에만 쓴다)
	 */
	private JsonNode call(RestClient client, Map<String, Object> body, boolean busyAsRetryable, Duration readTimeout) {
		try {
			return client.post()
					.uri("/v1beta/models/{model}:generateContent", properties.model())
					.header("x-goog-api-key", properties.apiKey())
					.contentType(MediaType.APPLICATION_JSON)
					.body(body)
					.retrieve()
					.body(JsonNode.class);
		} catch (RestClientResponseException e) {
			// 공급자 응답 본문(에러 문구)은 남기지 않는다. 상태 코드만 남긴다.
			log.warn("Gemini 식단표 호출 실패: status={}", e.getStatusCode().value());
			int status = e.getStatusCode().value();
			if (busyAsRetryable && (status == SERVICE_UNAVAILABLE || status == TOO_MANY_REQUESTS)) {
				// 과부하(503)나 분당 한도 초과(429)로 잠시 거절. 서버 작업이 쉬었다가 더 시도한다.
				// 무료 분당 한도는 OCR·레시피와 같이 쓰므로 1.5초 뒤 1번만 다시 부르면 같은 1분 안이라 또 거절된다
				throw new MealPlanAiBusyException();
			}
			throw new BusinessException(ErrorCode.AI_UPSTREAM_ERROR);
		} catch (ResourceAccessException e) {
			if (isTimeout(e)) {
				log.warn("Gemini 식단표 호출 시간 초과: {}", readTimeout);
				throw new BusinessException(ErrorCode.AI_TIMEOUT);
			}
			log.warn("Gemini 식단표 연결 실패: {}", e.getClass().getSimpleName());
			throw new BusinessException(ErrorCode.AI_UPSTREAM_ERROR);
		} catch (RestClientException e) {
			log.warn("Gemini 식단표 응답 처리 실패: {}", e.getClass().getSimpleName());
			throw new BusinessException(ErrorCode.AI_INVALID_RESPONSE);
		}
	}

	private static boolean isTimeout(Throwable e) {
		for (Throwable cause = e; cause != null; cause = cause.getCause()) {
			if (cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException) {
				return true;
			}
		}
		return false;
	}

	/** candidates[0].content.parts[].text를 이어 붙인다. 막히거나(안전 필터) 비거나 길이 제한으로 끊기면 실패로 본다. */
	private String extractText(JsonNode response) {
		if (response == null) {
			throw invalid("응답 없음");
		}
		if (response.path("promptFeedback").hasNonNull("blockReason")) {
			log.warn("Gemini가 식단표 요청을 거절함: blockReason={}",
					response.path("promptFeedback").path("blockReason").asString());
			throw new BusinessException(ErrorCode.AI_UPSTREAM_ERROR);
		}
		JsonNode candidate = response.path("candidates").path(0);
		String finishReason = candidate.path("finishReason").asString("");
		if (!finishReason.isEmpty() && !"STOP".equals(finishReason)) {
			log.warn("Gemini 식단표 응답이 완료되지 않음: finishReason={}", finishReason);
			throw new BusinessException("MAX_TOKENS".equals(finishReason)
					? ErrorCode.AI_INVALID_RESPONSE
					: ErrorCode.AI_UPSTREAM_ERROR);
		}
		StringBuilder text = new StringBuilder();
		for (JsonNode part : candidate.path("content").path("parts")) {
			text.append(part.path("text").asString(""));
		}
		if (text.isEmpty()) {
			throw invalid("빈 응답");
		}
		return text.toString();
	}

	/**
	 * 칸 모양으로 읽는다. 칸의 day는 시작일 = 1일째로 날짜로 바꾼다(범위 밖 날짜도 그대로 두고 검증기가 거른다).
	 * day·mealType·cookMinutes·재료 목록이 없거나 타입이 다르면, 또는 재료 이름이 비었거나 양이 0 이하면 실패다.
	 */
	List<GeneratedMealSlot> parse(String json, LocalDate startDate) {
		JsonNode root;
		try {
			root = jsonMapper.readTree(json);
		} catch (JacksonException e) {
			throw invalid("JSON이 아님");
		}
		if (root == null || !root.path("slots").isArray()) {
			throw invalid("slots 없음");
		}
		List<GeneratedMealSlot> slots = new ArrayList<>();
		for (JsonNode node : root.path("slots")) {
			slots.add(parseSlot(node, startDate));
		}
		return slots;
	}

	private GeneratedMealSlot parseSlot(JsonNode node, LocalDate startDate) {
		if (!node.path("day").isIntegralNumber()) {
			throw invalid("day가 정수가 아님");
		}
		MealType mealType = parseEnum(MealType.class, textOrNull(node.path("mealType")));
		if (mealType == null) {
			throw invalid("mealType이 끼니 코드가 아님");
		}
		LocalDate date = startDate.plusDays(node.path("day").asLong() - 1);
		if (node.path("skipped").asBoolean(false)) {
			// 냉장고 재료가 떨어져 못 만든 칸. 레시피 칸은 읽지 않는다
			return GeneratedMealSlot.skipped(date, mealType);
		}
		if (!node.path("cookMinutes").isIntegralNumber() || !node.path("ingredients").isArray()) {
			throw invalid("cookMinutes 또는 ingredients 모양이 틀림");
		}
		List<SlotIngredient> ingredients = new ArrayList<>();
		for (JsonNode item : node.path("ingredients")) {
			if (isRanOutFridgeLine(item)) {
				// 배분표에서 냉장고 재료가 바닥난 칸에 AI가 양 0을 적은 것(11-24 원문 확인: 양배추 0개인 "양배추볶음밥").
				// 주재료가 없는 레시피를 저장하지 않도록 칸을 못 만듦으로 바꾼다. 자르기가 그날에서 멈춘다
				log.warn("Gemini 식단표 응답: 냉장고 재료 양 0인 칸을 못 만듦으로 바꿈");
				return GeneratedMealSlot.skipped(date, mealType);
			}
			SlotIngredient ingredient = parseIngredient(item);
			if (ingredient != null) {
				ingredients.add(ingredient);
			}
		}
		List<String> steps = new ArrayList<>();
		for (JsonNode step : node.path("steps")) {
			steps.add(textOrNull(step));
		}
		return new GeneratedMealSlot(date, mealType, textOrNull(node.path("title")), node.path("cookMinutes").asInt(),
				textOrNull(node.path("tips")), ingredients, steps);
	}

	/** 냉장고 재료 줄인데 양이 0 이하(반올림 뒤 포함)인지. */
	private static boolean isRanOutFridgeLine(JsonNode item) {
		return item.path("fridgeIngredientId").isIntegralNumber() && item.path("amount").isNumber()
				&& normalizeAmount(item.path("amount").decimalValue()).signum() <= 0;
	}

	/**
	 * 14개 코드에 없는 단위의 줄과 냉장고에 없는 재료인데 양이 0 이하인 줄은 null(뺀다). "약간"(TO_TASTE)은 양을 비운다.
	 * 카테고리 코드가 12개 코드에 없으면 카테고리만 비우고 줄은 남긴다(실패로 보지 않음, 레시피 생성 #76과 같음).
	 * 이름이 빈 줄은 무슨 재료인지 몰라 레시피를 쓸 수 없으므로 형식 오류다.
	 */
	private SlotIngredient parseIngredient(JsonNode item) {
		RecipeUnit unit = parseEnum(RecipeUnit.class, textOrNull(item.path("unit")));
		if (unit == null) {
			return null;
		}
		Long fridgeIngredientId = item.path("fridgeIngredientId").isIntegralNumber()
				? item.path("fridgeIngredientId").asLong()
				: null;
		BigDecimal amount = unit == RecipeUnit.TO_TASTE || !item.path("amount").isNumber()
				? null
				: normalizeAmount(item.path("amount").decimalValue());
		String name = textOrNull(item.path("name"));
		if (name == null || name.isBlank()) {
			throw invalid("재료 이름 빈칸");
		}
		if (amount != null && amount.signum() <= 0) {
			log.warn("Gemini 식단표 응답: 냉장고에 없는 재료 중 양 0인 줄을 뺌");
			return null;
		}
		// 카테고리는 AI가 고른 값(12개 코드에 없으면 비움). 저장 전에 사전·냉장고 값이 먼저다(MealPlanIngredientCategories)
		IngredientCategoryCode categoryCode = parseEnum(IngredientCategoryCode.class,
				textOrNull(item.path("categoryCode")));
		return new SlotIngredient(fridgeIngredientId, name, amount, unit, categoryCode);
	}

	/** 소수 셋째 자리로 반올림하고 끝의 0을 지운다. 300이 3E+2로 바뀌지 않게 정수는 소수 자리 0으로 둔다. */
	private static BigDecimal normalizeAmount(BigDecimal amount) {
		BigDecimal stripped = amount.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP).stripTrailingZeros();
		return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
	}

	/** 앞뒤 공백·대소문자는 맞춰 주고, 없는 코드면 null */
	private static <E extends Enum<E>> E parseEnum(Class<E> type, String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		try {
			return Enum.valueOf(type, value.strip().toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static String textOrNull(JsonNode node) {
		return node.isString() ? node.asString() : null;
	}

	/** @param replace 칸 교체면 지시문 끝에 교체 규칙을 붙이고 데이터에 avoidTitles를 넣는다 */
	Map<String, Object> requestBody(MealPlanAiRequest request, boolean replace) {
		String userData;
		try {
			userData = jsonMapper.writeValueAsString(promptData(request, replace));
		} catch (JacksonException e) {
			throw new IllegalStateException("프롬프트 데이터를 만들 수 없습니다.", e);
		}
		Map<String, Object> generationConfig = new LinkedHashMap<>();
		generationConfig.put("responseMimeType", "application/json");
		generationConfig.put("responseSchema", RESPONSE_SCHEMA);
		generationConfig.put("temperature", 0.8);

		Map<String, Object> body = new LinkedHashMap<>();
		String instruction = replace
				? MealPlanPrompt.replaceInstruction(request.purpose())
				: MealPlanPrompt.systemInstruction(request.purpose());
		body.put("systemInstruction", Map.of("parts", List.of(Map.of("text", instruction))));
		body.put("contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", userData)))));
		body.put("generationConfig", generationConfig);
		return body;
	}

	/**
	 * 사용자 메시지에 넣을 데이터. 칸은 시작일 = 1일째로 번호를 붙이고, 냉장고 재료의 소비기한은 날짜 대신
	 * "며칠째까지 쓸 수 있는지"(usableUntilDay)로 보낸다. 덮어쓰기에서 남기는 칸은 넣지 않는다.
	 * 칸 교체는 그 칸 날짜가 1일째이고, 주재료로 쓰지 않을 냉장고 재료(avoidMainIngredientIds)와 피할 요리 이름(avoidTitles)을 더한다.
	 * 생성은 칸마다 서버가 정한 주재료(mainIngredientId·mainAmount, 못 채우는 칸은 noMainLeft)와 주재료마다 남은 양(spareAmount)을
	 * 더한다(D4). 배정이 없으면(칸 교체) 넣지 않는다.
	 */
	static Map<String, Object> promptData(MealPlanAiRequest request, boolean replace) {
		MealSchedule schedule = request.schedule();
		LocalDate startDate = schedule.startDate();
		List<Map<String, Object>> slots = new ArrayList<>();
		for (LocalDate date : schedule.dates()) {
			for (MealType mealType : schedule.mealTypesOn(date)) {
				Map<String, Object> slot = new LinkedHashMap<>();
				slot.put("day", dayNumber(startDate, date));
				slot.put("date", date.toString());
				slot.put("mealType", mealType.name());
				putMainAssignment(slot, request.mainAssignment(), new MealSlotKey(date, mealType));
				slots.add(slot);
			}
		}
		Map<String, Object> data = new LinkedHashMap<>();
		data.put("purpose", request.purpose().name());
		data.put("servings", request.servings());
		data.put("slots", slots);
		data.put("fridgeIngredients", request.ingredients().stream()
				.map(stock -> fridgeItem(stock, startDate, request.servings(), request.mainAssignment())).toList());
		data.put("excludedAllergenCodes", request.excludedAllergenCodes().stream().map(Enum::name).toList());
		// 코드만으로는 간장(대두·밀)·마요네즈(난류) 같은 가공품을 AI가 놓치므로 서버의 재료 이름 표도 보낸다(#192 MEAL-11)
		data.put("excludedIngredientNames", AllergenIngredients.of(request.excludedAllergenCodes()).names());
		if (replace) {
			data.put("avoidMainIngredientIds", request.avoidMainIngredientIds());
			data.put("avoidTitles", request.avoidTitles());
		}
		// 참고 레시피(#576): 찾은 것이 있을 때만 넣는다(없으면 지금과 같은 데이터).
		// 재료는 ReferenceRecipe.select가 이미 재료 사전 이름으로 바꾼 것이라 공유한 회원이 적은 원문이 들어가지 않는다.
		// 재료 원문이 든 제목은 select가 null로 바꿔 두므로 그 항목은 title 없이 재료만 보낸다

		if (!request.referenceRecipes().isEmpty()) {
			data.put("referenceRecipes", request.referenceRecipes().stream().map(GeminiMealPlanAdapter::referenceItem)
					.toList());
		}
		return data;
	}

	/**
	 * 서버가 정한 칸의 주재료(D4). 배정하지 않은 요청(칸 교체)이면 아무것도 넣지 않는다. 배정했는데 그 칸이 없으면(첫날부터 모자란
	 * 경우 포함) noMainLeft. 양을 판단할 수 없는 주재료는 mainAmount 없이.
	 */
	private static void putMainAssignment(Map<String, Object> slot, MealPlanMainAssignment.Result assignment,
			MealSlotKey key) {
		if (!assignment.applied()) {
			return;
		}
		MealPlanMainAssignment.Assigned assigned = assignment.slots().get(key);
		if (assigned == null) {
			slot.put("noMainLeft", true);
			return;
		}
		slot.put("mainIngredientId", assigned.ingredientId());
		if (assigned.amount() != null) {
			slot.put("mainAmount", assigned.amount());
		}
	}

	private static Map<String, Object> referenceItem(ReferenceRecipe recipe) {
		Map<String, Object> item = new LinkedHashMap<>();
		if (recipe.title() != null) {
			item.put("title", recipe.title());
		}
		item.put("ingredients", recipe.ingredientNames());
		return item;
	}

	/**
	 * 주재료 최소량을 정할 수 있는 재료(고기·생선·계란·두부·김치·면)에는 n인분 한 끼 주재료 양(mainAmountPerMeal)과
	 * 그 재료를 주재료로 쓸 수 있는 끼니 수(mainMealsPossible)를 서버가 계산해 넣는다(#556, AI가 나눗셈을 틀려 양을 줄이던 것).
	 */
	private static Map<String, Object> fridgeItem(FridgeStock stock, LocalDate startDate, int servings,
			MealPlanMainAssignment.Result assignment) {
		Map<String, Object> item = new LinkedHashMap<>();
		item.put("ingredientId", stock.ingredientId());
		item.put("name", stock.name());
		item.put("amount", stock.amount());
		item.put("unit", stock.unit().name());
		item.put("usableUntilDay", dayNumber(startDate, stock.expirationDate()));
		MealPlanMainPortion.perMeal(stock, servings).ifPresent(perMeal -> {
			item.put("mainAmountPerMeal", perMeal);
			item.put("mainMealsPossible", MealPlanMainPortion.mealsPossible(stock, servings).orElseThrow());
		});
		// 주재료로 배정하고 남은 양(D4): 그 안에서는 다른 칸의 곁재료로 써도 된다(김치볶음밥에 달걀 등)
		if (assignment.spare().containsKey(stock.ingredientId())) {
			item.put("spareAmount", assignment.spare().get(stock.ingredientId()));
		}
		// 채소 곁재료 한 끼 양(12-04 E3: 3인분에 대파 1단씩 써서 곁재료가 먼저 떨어짐)
		MealPlanSidePortion.perMeal(stock, servings).ifPresent(perMeal -> {
			item.put("sideAmountPerMeal", perMeal);
			item.put("sideMealsPossible", MealPlanSidePortion.mealsPossible(stock, servings).orElseThrow());
		});
		return item;
	}

	/** 시작일 = 1일째 */
	static long dayNumber(LocalDate startDate, LocalDate date) {
		return ChronoUnit.DAYS.between(startDate, date) + 1;
	}

	/** 끼니 코드 목록(스키마 enum) */
	private static final List<String> MEAL_TYPES = Arrays.stream(MealType.values()).map(Enum::name).toList();

	/** menuPlan의 staple 값(쌀·면·빵이 없으면 없음). MENU_PLAN_SCHEMA보다 먼저 둔다(정적 초기화 순서). */
	private static final List<String> STAPLES = List.of("쌀", "면", "빵", "없음");

	/**
	 * 냉장고 재료 배분표. 칸을 쓰기 전에 재료별로 어느 칸에 얼마를 쓸지 먼저 쓰게 해 합계 초과를 줄인다
	 * (11-24 실측: 지시 문장만으로는 계란 12~19개/10개처럼 합계가 넘쳐 3일 안팎에서 잘림). 서버는 읽지 않는다(자르기가 최종 판단).
	 * 11-30: 가진 양(stock)과 칸마다 쓴 뒤 남은 양(remainingAfter)을 적게 했다. 끼니당 냉장고 재료를 늘리자 재료 양이
	 * 넘쳐 잘리는 일이 많아(실측 9조합 중 7개), 남은 양을 직접 계산해 적게 해 넘침을 줄이려는 것이다.
	 */
	private static final Map<String, Object> FRIDGE_PLAN_SCHEMA = Map.of(
			"type", "ARRAY",
			"items", Map.of(
					"type", "OBJECT",
					"properties", Map.of(
							"ingredientId", Map.of("type", "INTEGER"),
							"stock", Map.of("type", "NUMBER", "description", "그 재료의 amount(가진 양)"),
							"uses", Map.of(
									"type", "ARRAY",
									"items", Map.of(
											"type", "OBJECT",
											"properties", Map.of(
													"day", Map.of("type", "INTEGER"),
													"mealType", Map.of("type", "STRING", "enum", MEAL_TYPES),
													"amount", Map.of("type", "NUMBER"),
													"remainingAfter", Map.of("type", "NUMBER", "description",
															"이 칸에 쓴 뒤 남은 양(바로 앞의 남은 양 - amount). 0보다 작으면 안 된다")),
											"propertyOrdering", List.of("day", "mealType", "amount", "remainingAfter"),
											"required", List.of("day", "mealType", "amount", "remainingAfter"))),
							"total", Map.of("type", "NUMBER")),
					"propertyOrdering", List.of("ingredientId", "stock", "uses", "total"),
					"required", List.of("ingredientId", "stock", "uses", "total")));

	/**
	 * 메뉴 목록. 칸마다 이름·주재료·조리법만 먼저 쓰게 해 같은 요리 반복을 줄인다
	 * (11-24 실측: 같은 이름 2번, 아침이 매일 계란+김치). 칸마다 쓸 냉장고 재료도 먼저 적게 해 냉장고 재료 없는 칸이
	 * 앞쪽 날에 끼어 일수가 0일로 잘리는 것을 줄인다(11-24 냉장고 B·C 실측). 서버는 읽지 않는다.
	 * <p>
	 * coreIngredients(#556, 12-04): 양념·물·쌀·면·빵을 뺀 재료를 칸마다 3개 이상 먼저 정하게 한다(minItems).
	 * 지시문에 "반드시 3가지"만 두니 AI가 냉장고 재료만 2가지 쓰고 사야 할 곁재료를 넣지 않아 36칸 중 7칸만 통과했다
	 * (round3/ai-raw.md). 주재료 양을 서버 계산값으로 풀었을 때처럼 규칙보다 형식으로 강제한다.
	 * <p>
	 * staple(12-07 정밀 분석): 덮밥·볶음밥·죽의 coreIngredients에 쌀을 넣어 3개를 채우고(돼지고기·양파·쌀) 서버는 쌀을 세지 않아
	 * 그 칸이 못 만든 칸이 됐다(3가지 미만 48칸 중 37칸, 한 응답의 점심이 한꺼번에 걸려 0일, 아침만 고르면 실패). 쌀·면·빵을 적을
	 * 칸을 coreIngredients 앞에 따로 두어 그곳에 적게 한다. 시제품 실측(주재료 배정과 함께)에서 3가지 미만 칸 7% → 1%.
	 * 서버는 읽지 않는다.
	 * <p>
	 * seasonings(12-07 로컬 확인): 지시문에 "맛을 내는 데 필요한 양념은 넣는다"만 있어 식용유 하나로 끝나고 간을 하지 않는 칸이
	 * 나왔다(측정용 냉장고 5~18%, 무작위 냉장고 48칸 중 44%, 냉장고에 소금·간장이 있어도). 재료 3가지처럼 간 맞추는 양념을
	 * 1개 이상 먼저 적게 한다(minItems). 기름은 간이 아니라 세지 않는다. 서버는 읽지 않는다.
	 */
	private static final Map<String, Object> MENU_PLAN_SCHEMA = Map.of(
			"type", "ARRAY",
			"items", Map.of(
					"type", "OBJECT",
					"properties", Map.of(
							"day", Map.of("type", "INTEGER"),
							"mealType", Map.of("type", "STRING", "enum", MEAL_TYPES),
							"title", Map.of("type", "STRING"),
							"mainIngredient", Map.of("type", "STRING"),
							"staple", Map.of("type", "STRING", "enum", STAPLES, "description",
									"이 요리에 들어가는 밥·면·빵. 없으면 없음. 여기 적은 것은 coreIngredients에 넣지 않는다"),
							"coreIngredients", Map.of("type", "ARRAY", "minItems", MealPlanCoreIngredients.MIN,
									"description", "양념·물과 staple(쌀·밥·면·빵)을 뺀 서로 다른 재료. 쌀·밥·면·빵은 여기에 쓰지 않는다. "
											+ "냉장고 재료가 모자라면 BUY(사야 할 재료)로 채운다",
									"items", Map.of(
											"type", "OBJECT",
											"properties", Map.of(
													"name", Map.of("type", "STRING"),
													"source", Map.of("type", "STRING", "enum", List.of("FRIDGE", "BUY"))),
											"propertyOrdering", List.of("name", "source"),
											"required", List.of("name", "source"))),
							"seasonings", Map.of("type", "ARRAY", "minItems", 1, "items", Map.of("type", "STRING"),
									"description", "간을 맞추는 양념(소금·간장·된장·고추장·굴소스·고춧가루 등) 1개 이상. "
											+ "식용유·참기름 같은 기름은 세지 않는다. 냉장고에 있는 양념을 먼저 쓴다"),
							"fridgeIngredientIds", Map.of("type", "ARRAY", "items", Map.of("type", "INTEGER"), "description",
									"이 칸에 쓸 냉장고 재료 id. 냉장고 재료가 남아 있는 동안은 1개 이상"),
							"method", Map.of("type", "STRING", "description", "볶음·국·찌개·구이·무침·조림·찜·죽 같은 조리법")),
					"propertyOrdering", List.of("day", "mealType", "title", "mainIngredient", "staple", "coreIngredients",
							"seasonings", "fridgeIngredientIds", "method"),
					"required", List.of("day", "mealType", "title", "mainIngredient", "staple", "coreIngredients",
							"seasonings", "fridgeIngredientIds", "method")));

	/**
	 * Gemini 응답 스키마(OpenAPI 부분집합). 메뉴 목록(menuPlan) → 배분표(fridgePlan) → 칸(slots) 순서로 쓰게 한다.
	 * parse는 slots만 읽는다.
	 */
	static final Map<String, Object> RESPONSE_SCHEMA = Map.of(
			"type", "OBJECT",
			"propertyOrdering", List.of("menuPlan", "fridgePlan", "slots"),
			"properties", Map.of(
					"menuPlan", MENU_PLAN_SCHEMA,
					"fridgePlan", FRIDGE_PLAN_SCHEMA,
					"slots", Map.of(
							"type", "ARRAY",
							"items", Map.of(
									"type", "OBJECT",
									"properties", Map.of(
											"day", Map.of("type", "INTEGER"),
											"mealType", Map.of("type", "STRING", "enum", MEAL_TYPES),
											"skipped", Map.of("type", "BOOLEAN", "description",
													"냉장고 재료가 떨어져 만들 수 없는 칸이면 true(레시피는 비운다)"),
											"title", Map.of("type", "STRING"),
											"cookMinutes", Map.of("type", "INTEGER"),
											"tips", Map.of("type", "STRING", "nullable", true),
											"ingredients", Map.of(
													"type", "ARRAY",
													"items", Map.of(
															"type", "OBJECT",
															"properties", Map.of(
																	"fridgeIngredientId",
																	Map.of("type", "INTEGER", "nullable", true),
																	"name", Map.of("type", "STRING", "description",
																			"재료 이름. 밥이 필요하면 \"밥\"이 아니라 \"쌀\"로 쓴다"),
																	"amount", Map.of("type", "NUMBER", "nullable", true),
																	"unit", Map.of("type", "STRING", "enum",
																			Arrays.stream(RecipeUnit.values())
																					.map(Enum::name).toList()),
																	"categoryCode", Map.of("type", "STRING",
																			"nullable", true, "enum",
																			Arrays.stream(IngredientCategoryCode.values())
																					.map(Enum::name).toList())),
															"required", List.of("name", "unit"))),
											"steps", Map.of("type", "ARRAY", "items", Map.of("type", "STRING"))),
									"propertyOrdering", List.of("day", "mealType", "skipped", "title", "cookMinutes",
											"tips", "ingredients", "steps"),
									"required", List.of("day", "mealType", "skipped", "title", "cookMinutes",
											"ingredients", "steps")))),
			"required", List.of("menuPlan", "fridgePlan", "slots"));

	/** 형식 오류. 어느 검사에서 실패했는지만 남기고 응답 내용(재료 이름 등)은 남기지 않는다. */
	private static BusinessException invalid(String reason) {
		log.warn("Gemini 식단표 응답 형식 오류: {}", reason);
		return new BusinessException(ErrorCode.AI_INVALID_RESPONSE);
	}
}
