package com.remake.recipe.adapter.out.tts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.remake.global.config.TypecastProperties;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;

// Spring 없이 가짜 Typecast 서버(MockRestServiceServer)로 요청 모양, 캐시, 에러 변환을 확인한다. 실제 API는 부르지 않는다.
class TypecastSpeechAdapterTest {

	private static final String BASE_URL = "http://typecast.test";
	private static final String ENDPOINT = BASE_URL + "/v1/text-to-speech";
	private static final MediaType AUDIO_MPEG = MediaType.parseMediaType("audio/mpeg");
	private static final byte[] MP3 = {0x49, 0x44, 0x33, 0x04, 0x00, 0x7f};

	private MockRestServiceServer server;
	private TypecastSpeechAdapter adapter;

	@BeforeEach
	void setUp() {
		adapter = adapterWithKey("test-key");
	}

	private TypecastSpeechAdapter adapterWithKey(String apiKey) {
		RestClient.Builder builder = RestClient.builder();
		server = MockRestServiceServer.bindTo(builder).build();
		RestClient restClient = builder.baseUrl(BASE_URL).build();
		return new TypecastSpeechAdapter(restClient,
				new TypecastProperties(apiKey, "test-voice", "test-model", BASE_URL));
	}

	@Test
	void 정상_응답이면_MP3_바이트를_돌려주고_요청_헤더와_본문이_맞다() {
		server.expect(requestTo(ENDPOINT))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header("X-API-KEY", "test-key"))
				.andExpect(header("Content-Type", containsString("application/json")))
				.andExpect(header("Accept", "audio/mpeg"))
				.andExpect(jsonPath("$.model").value("test-model"))
				.andExpect(jsonPath("$.voice_id").value("test-voice"))
				.andExpect(jsonPath("$.text").value("냄비에 물을 끓인다."))
				.andExpect(jsonPath("$.language").value("kor"))
				.andExpect(jsonPath("$.output.audio_format").value("mp3"))
				.andRespond(withSuccess(MP3, AUDIO_MPEG));

		byte[] audio = adapter.synthesize("냄비에 물을 끓인다.");

		assertThat(audio).isEqualTo(MP3);
		server.verify();
	}

	@Test
	void 같은_글을_다시_요청하면_캐시에서_돌려주고_외부를_부르지_않는다() {
		// expect를 한 번만 걸어 두므로 두 번째 호출이 나가면 MockRestServiceServer가 실패한다.
		server.expect(requestTo(ENDPOINT))
				.andRespond(withSuccess(MP3, AUDIO_MPEG));

		byte[] first = adapter.synthesize("불을 끈다.");
		byte[] second = adapter.synthesize("불을 끈다.");

		assertThat(first).isEqualTo(MP3);
		assertThat(second).isEqualTo(MP3);
		server.verify();
	}

	@Test
	void 글이_다르면_캐시를_공유하지_않는다() {
		server.expect(requestTo(ENDPOINT)).andRespond(withSuccess(MP3, AUDIO_MPEG));
		server.expect(requestTo(ENDPOINT)).andRespond(withSuccess(new byte[] {9, 9}, AUDIO_MPEG));

		assertThat(adapter.synthesize("첫 번째 단계")).isEqualTo(MP3);
		assertThat(adapter.synthesize("두 번째 단계")).isEqualTo(new byte[] {9, 9});
		server.verify();
	}

	@Test
	void API_키가_없으면_호출하지_않고_AI_UPSTREAM_ERROR이다() {
		TypecastSpeechAdapter noKey = adapterWithKey("");

		assertThatThrownBy(() -> noKey.synthesize("불을 끈다."))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_UPSTREAM_ERROR));
		server.verify();
	}

	@Test
	void 업스트림이_500이면_AI_UPSTREAM_ERROR이다() {
		server.expect(requestTo(ENDPOINT)).andRespond(withServerError());

		assertThatThrownBy(() -> adapter.synthesize("불을 끈다."))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_UPSTREAM_ERROR));
	}

	@Test
	void 빈_응답은_AI_UPSTREAM_ERROR이고_캐시하지_않는다() {
		server.expect(requestTo(ENDPOINT)).andRespond(withSuccess(new byte[0], AUDIO_MPEG));
		server.expect(requestTo(ENDPOINT)).andRespond(withSuccess(MP3, AUDIO_MPEG));

		assertThatThrownBy(() -> adapter.synthesize("불을 끈다."))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_UPSTREAM_ERROR));
		// 빈 응답이 저장됐다면 여기서 외부를 부르지 않고 실패했을 것이다.
		assertThat(adapter.synthesize("불을 끈다.")).isEqualTo(MP3);
		server.verify();
	}
}
