package com.remake.recipe.adapter.out.tts;

import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.remake.global.config.TypecastProperties;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.recipe.application.port.out.SynthesizeSpeechPort;

/**
 * Typecast text-to-speech API로 조리 단계를 MP3로 만든다.
 * <p>
 * 같은 글(모델·목소리 포함)은 메모리에 최근 사용 순으로 64개까지 저장해 다시 부르지 않는다. 한 개가 100KB 안팎이라
 * 최대 6~8MB이고, 2GB 운영 컨테이너에서 부담이 없다. 같은 글을 동시에 요청하면 한 번만 부르고 나머지는 그 결과를 기다린다.
 * 빈 응답은 저장하지 않는다. 넣는 글은 DB에 저장된 조리 단계뿐이다.
 */
@Component
public class TypecastSpeechAdapter implements SynthesizeSpeechPort {

	private static final Logger log = LoggerFactory.getLogger(TypecastSpeechAdapter.class);

	static final int MAX_CACHE_ENTRIES = 64;

	private static final MediaType AUDIO_MPEG = MediaType.parseMediaType("audio/mpeg");

	private final RestClient restClient;
	private final TypecastProperties properties;

	/** 접근 순서 LinkedHashMap으로 만든 LRU. 모든 접근을 자기 자신으로 동기화한다. */
	private final Map<String, byte[]> cache = new LinkedHashMap<>(MAX_CACHE_ENTRIES + 1, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, byte[]> eldest) {
			return size() > MAX_CACHE_ENTRIES;
		}
	};

	/** 지금 부르고 있는 글. 같은 글이 또 오면 새로 부르지 않고 이 결과를 기다린다. */
	private final ConcurrentHashMap<String, CompletableFuture<byte[]>> inFlight = new ConcurrentHashMap<>();

	public TypecastSpeechAdapter(@Qualifier(TypecastClientConfig.TYPECAST_REST_CLIENT) RestClient restClient,
			TypecastProperties properties) {
		this.restClient = restClient;
		this.properties = properties;
	}

	@Override
	public byte[] synthesize(String text) {
		if (!properties.hasApiKey()) {
			log.warn("Typecast API 키가 없어 음성을 만들지 않습니다. backend/.env에 TYPECAST_API_KEY를 넣으세요.");
			throw new BusinessException(ErrorCode.AI_UPSTREAM_ERROR);
		}
		String key = properties.model() + ":" + properties.voiceId() + ":" + text;
		byte[] cached = cacheGet(key);
		if (cached != null) {
			return cached;
		}

		CompletableFuture<byte[]> mine = new CompletableFuture<>();
		CompletableFuture<byte[]> running = inFlight.putIfAbsent(key, mine);
		if (running != null) {
			return await(running);
		}
		try {
			// 앞선 호출이 방금 끝나 저장만 하고 사라졌을 수 있으니 한 번 더 확인한다.
			byte[] again = cacheGet(key);
			byte[] audio = again != null ? again : call(text);
			if (again == null) {
				cachePut(key, audio);
			}
			mine.complete(audio);
			return audio;
		} catch (Throwable t) {
			mine.completeExceptionally(t);
			throw t;
		} finally {
			inFlight.remove(key, mine);
		}
	}

	private byte[] call(String text) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("model", properties.model());
		body.put("voice_id", properties.voiceId());
		body.put("text", text);
		body.put("language", "kor");
		body.put("output", Map.of("audio_format", "mp3"));

		byte[] audio;
		try {
			audio = restClient.post()
					.uri("/v1/text-to-speech")
					.header("X-API-KEY", properties.apiKey())
					.contentType(MediaType.APPLICATION_JSON)
					.accept(AUDIO_MPEG)
					.body(body)
					.retrieve()
					.body(byte[].class);
		} catch (RestClientResponseException e) {
			// 공급자 응답 본문(에러 문구)은 남기지 않는다. 상태 코드만 남긴다.
			log.warn("Typecast 호출 실패: status={}", e.getStatusCode().value());
			throw new BusinessException(ErrorCode.AI_UPSTREAM_ERROR);
		} catch (ResourceAccessException e) {
			if (isTimeout(e)) {
				log.warn("Typecast 호출 시간 초과: {}", TypecastClientConfig.READ_TIMEOUT);
				throw new BusinessException(ErrorCode.AI_TIMEOUT);
			}
			log.warn("Typecast 연결 실패: {}", e.getClass().getSimpleName());
			throw new BusinessException(ErrorCode.AI_UPSTREAM_ERROR);
		} catch (RestClientException e) {
			log.warn("Typecast 응답 처리 실패: {}", e.getClass().getSimpleName());
			throw new BusinessException(ErrorCode.AI_UPSTREAM_ERROR);
		}
		if (audio == null || audio.length == 0) {
			log.warn("Typecast 응답이 비어 있습니다.");
			throw new BusinessException(ErrorCode.AI_UPSTREAM_ERROR);
		}
		return audio;
	}

	private static byte[] await(CompletableFuture<byte[]> running) {
		try {
			return running.join();
		} catch (CompletionException e) {
			if (e.getCause() instanceof RuntimeException runtime) {
				throw runtime;
			}
			throw new BusinessException(ErrorCode.AI_UPSTREAM_ERROR);
		}
	}

	private byte[] cacheGet(String key) {
		synchronized (cache) {
			return cache.get(key);
		}
	}

	private void cachePut(String key, byte[] audio) {
		if (audio.length == 0) {
			return;
		}
		synchronized (cache) {
			cache.put(key, audio);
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
}
