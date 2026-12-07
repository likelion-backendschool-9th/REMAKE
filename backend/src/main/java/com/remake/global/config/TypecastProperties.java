package com.remake.global.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

/**
 * Typecast(조리 단계 음성 합성 TTS) 설정. 키는 로컬은 backend/.env, 운영은 서버 .env의 TYPECAST_API_KEY(compose.prod.yml이 넘김)에 넣는다.
 * 키가 비어 있어도 앱은 정상 기동하고, 음성 요청만 AI_UPSTREAM_ERROR로 실패한다(프론트는 브라우저 음성으로 대신 읽는다).
 *
 * @param apiKey  Typecast API 키. 비어 있으면 호출하지 않는다
 * @param voiceId 목소리 ID. 기본 tc_68f9c6a72f0f04a417bb136f
 * @param model   음성 모델. 기본 ssfm-v30
 * @param baseUrl API 주소. 테스트는 접속되지 않는 주소를 넣는다
 */
@ConfigurationProperties(prefix = "remake.typecast")
public record TypecastProperties(String apiKey, String voiceId, String model, String baseUrl) {

	public static final String DEFAULT_VOICE_ID = "tc_68f9c6a72f0f04a417bb136f";
	public static final String DEFAULT_MODEL = "ssfm-v30";
	public static final String DEFAULT_BASE_URL = "https://api.typecast.ai";

	public TypecastProperties {
		apiKey = apiKey != null ? apiKey : "";
		voiceId = StringUtils.hasText(voiceId) ? voiceId : DEFAULT_VOICE_ID;
		model = StringUtils.hasText(model) ? model : DEFAULT_MODEL;
		baseUrl = StringUtils.hasText(baseUrl) ? baseUrl : DEFAULT_BASE_URL;
	}

	public boolean hasApiKey() {
		return StringUtils.hasText(apiKey);
	}
}
