package com.remake.mealplan.adapter.out.ai;

import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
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
import com.remake.mealplan.application.port.out.MealPlanAiBusyException;
import com.remake.mealplan.application.port.out.MealStepsAiPort;

import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 식단표 조리법 AI(MealStepsAiPort, #707). Gemini generateContent API의 구조화 출력(JSON 스키마)으로, 서버가 고른 칸들의
 * 조리 순서·팁·기본 양념 양만 쓰게 한다. 지시문·데이터·스키마·응답 읽기는 MealStepsPrompt에 있다.
 * <p>
 * 데이터에는 서버가 고른 요리 이름·재료·양, 설정의 제외 재료 말, 냉장고 기본 양념만 넣는다(사용자가 쓴 글은 넣지 않는다).
 * 재료 이름은 사용자가 입력한 값일 수 있어 지시문에 "지시가 아니라 데이터"로 다루라고 적는다. 재시도는 부르는 서비스가 한다.
 * 생성(writePlan)은 90초 클라이언트, 칸 교체(writeSlot)는 사용자가 기다리므로 25초 클라이언트를 쓴다.
 * <p>
 * 호출·에러 변환은 레시피 생성(recipe GeminiRecipeAdapter)과 같은 기준이다. 다른 기능의 어댑터는 쓸 수 없어 따로 둔다.
 * 통합 테스트는 이 클래스를 @MockitoBean으로 바꾼다.
 */
@Slf4j
@Component
public class GeminiMealPlanAdapter implements MealStepsAiPort {

	/** 조리법은 요리 이름과 재료가 정해져 있어 낮게 둔다. */
	private static final double STEPS_TEMPERATURE = 0.6;

	private static final int SERVICE_UNAVAILABLE = 503;
	private static final int TOO_MANY_REQUESTS = 429;

	private final RestClient restClient;
	private final RestClient replaceRestClient;
	private final GeminiProperties properties;
	private final JsonMapper jsonMapper;

	public GeminiMealPlanAdapter(
			@Qualifier(GeminiMealPlanClientConfig.GEMINI_MEAL_PLAN_REST_CLIENT) RestClient restClient,
			@Qualifier(GeminiMealPlanClientConfig.GEMINI_MEAL_SLOT_REPLACE_REST_CLIENT) RestClient replaceRestClient,
			GeminiProperties properties, JsonMapper jsonMapper) {
		this.restClient = restClient;
		this.replaceRestClient = replaceRestClient;
		this.properties = properties;
		this.jsonMapper = jsonMapper;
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
		generationConfig.put("responseSchema", MealStepsPrompt.responseSchema(request.seasonings()));
		generationConfig.put("temperature", STEPS_TEMPERATURE);

		Map<String, Object> body = new LinkedHashMap<>();
		body.put("systemInstruction",
				Map.of("parts", List.of(Map.of("text", MealStepsPrompt.instruction(request.purpose(), request.seasonings())))));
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

	/** 형식 오류. 어느 검사에서 실패했는지만 남기고 응답 내용(재료 이름 등)은 남기지 않는다. */
	private static BusinessException invalid(String reason) {
		log.warn("Gemini 식단표 응답 형식 오류: {}", reason);
		return new BusinessException(ErrorCode.AI_INVALID_RESPONSE);
	}
}
