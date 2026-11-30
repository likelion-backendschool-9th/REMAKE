package com.remake.receipt.adapter.out.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.remake.global.config.GeminiProperties;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.receipt.application.port.out.ReadReceiptTextPort.ClassifiedFood;

import tools.jackson.databind.json.JsonMapper;

class GeminiReceiptTextAdapterTest {

	private static final byte[] JPEG = {(byte) 0xff, (byte) 0xd8, (byte) 0xff};
	private final HttpClient http = mock(HttpClient.class);

	@Test
	@SuppressWarnings("unchecked")
	void 공용_키와_모델과_주소로_호출하고_최종_판독_텍스트만_가져온다() {
		HttpResponse<String> response = mock(HttpResponse.class);
		when(response.statusCode()).thenReturn(200);
		when(response.body()).thenReturn("""
				{"candidates":[{"finishReason":"STOP","content":{"parts":[
				  {"thought":true,"text":"ignored"},
				  {"text":"구매일: 2026-11-24"}
				]}}]}
				""");
		when(http.sendAsync(any(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
				.thenReturn(CompletableFuture.completedFuture(response));
		var adapter = new GeminiReceiptTextAdapter(new GeminiProperties("test-key", "gemini-custom", "https://gemini.example/", Duration.ofSeconds(25)),
				JsonMapper.builder().build(), http);

		assertThat(adapter.read(JPEG, Duration.ofSeconds(2))).isEqualTo("구매일: 2026-11-24");

		var request = ArgumentCaptor.forClass(HttpRequest.class);
		verify(http).sendAsync(request.capture(), any());
		assertThat(request.getValue().uri().toString())
				.isEqualTo("https://gemini.example/v1beta/models/gemini-custom:generateContent");
		assertThat(request.getValue().headers().firstValue("x-goog-api-key")).contains("test-key");
		assertThat(request.getValue().timeout()).contains(Duration.ofSeconds(2));
	}

	@Test
	@SuppressWarnings("unchecked")
	void 분류_응답에서_중복_인덱스와_범위를_벗어난_후보를_제외한다() {
		var json = JsonMapper.builder().build();
		HttpResponse<String> response = mock(HttpResponse.class);
		when(response.statusCode()).thenReturn(200);
		var envelope = json.createObjectNode();
		envelope.putArray("candidates").addObject().put("finishReason", "STOP")
				.putObject("content").putArray("parts").addObject().put("text", """
						[
						  {"index":0,"name":"햇감자","baseName":"감자"},
						  {"index":1,"name":"사과"},
						  {"index":1,"name":"배"},
						  {"index":"2","name":"두부"},
						  {"index":10,"name":"고등어"}
						]
						""");
		when(response.body()).thenReturn(json.writeValueAsString(envelope));
		when(http.sendAsync(any(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
				.thenReturn(CompletableFuture.completedFuture(response));
		var adapter = new GeminiReceiptTextAdapter(new GeminiProperties("test-key", null, null, null), json, http);

		assertThat(adapter.classifyUnmatched(List.of("햇감자", "과일세트", "두부틀"), Duration.ofSeconds(2)))
				.hasSize(1).containsEntry(0, new ClassifiedFood("햇감자", "감자"));
	}

	@Test
	void 키가_없으면_외부_호출을_하지_않는다() {
		var adapter = new GeminiReceiptTextAdapter(new GeminiProperties("", null, null, null),
				JsonMapper.builder().build(), http);

		assertThatThrownBy(() -> adapter.read(JPEG, Duration.ofSeconds(2)))
				.isInstanceOfSatisfying(BusinessException.class,
						error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.OCR_UPSTREAM_ERROR));
		verifyNoInteractions(http);
	}
	@Test
	void Gemini_제한_시간이_지나면_OCR_TIMEOUT으로_응답한다() {
		when(http.sendAsync(any(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
				.thenReturn(CompletableFuture.failedFuture(new HttpTimeoutException("timeout")));
		var adapter = new GeminiReceiptTextAdapter(new GeminiProperties("test-key", null, null, null),
				JsonMapper.builder().build(), http);

		assertThatThrownBy(() -> adapter.read(JPEG, Duration.ofSeconds(2)))
				.isInstanceOfSatisfying(BusinessException.class,
						error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.OCR_TIMEOUT));
	}

	@Test
	@SuppressWarnings("unchecked")
	void Gemini_요청_한도에_걸리면_OCR_UPSTREAM_ERROR로_응답한다() {
		HttpResponse<String> response = mock(HttpResponse.class);
		when(response.statusCode()).thenReturn(429);
		when(http.sendAsync(any(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
				.thenReturn(CompletableFuture.completedFuture(response));
		var adapter = new GeminiReceiptTextAdapter(new GeminiProperties("test-key", null, null, null),
				JsonMapper.builder().build(), http);

		assertThatThrownBy(() -> adapter.read(JPEG, Duration.ofSeconds(2)))
				.isInstanceOfSatisfying(BusinessException.class,
						error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.OCR_UPSTREAM_ERROR));
	}
}
