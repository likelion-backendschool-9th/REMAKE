package com.remake.global.security;

import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.support.IntegrationTestSupport;

/**
 * 짧은 시간 과다 호출 제한(#444). 다른 통합 테스트는 끄고 여기서만 켠다.
 * 켜는 방법은 부모의 설정 spy에 enabled()를 stub하는 것이다. @TestPropertySource로 켜면 앱이 하나 더 뜬다.
 * 호출 횟수 기록은 모든 테스트가 같은 앱에서 함께 쓴다. 부모의 cleanUp이 테스트마다 켠 설정을 되돌리고 횟수 기록을 지운다.
 */
class RateLimitApiTest extends IntegrationTestSupport {

	@BeforeEach
	void enableRateLimit() {
		doReturn(true).when(rateLimitProperties).enabled();
	}

	private static MockHttpServletRequestBuilder fromIp(MockHttpServletRequestBuilder request, String ip) {
		return request.with(r -> {
			r.setRemoteAddr(ip);
			return r;
		});
	}

	@Test
	void 공개_API는_IP당_1분_20회를_넘으면_429와_Retry_After를_준다() throws Exception {
		for (int i = 0; i < 20; i++) {
			mockMvc.perform(fromIp(post("/api/v1/public/auth/refresh"), "10.0.0.1"))
					.andExpect(status().is4xxClientError())
					.andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not("RATE_LIMITED")));
		}
		mockMvc.perform(fromIp(post("/api/v1/public/auth/refresh"), "10.0.0.1"))
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("RATE_LIMITED"))
				.andExpect(header().string("Retry-After", "60"));
		// 다른 IP는 막지 않는다
		mockMvc.perform(fromIp(post("/api/v1/public/auth/refresh"), "10.0.0.2"))
				.andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not("RATE_LIMITED")));
		// 1분이 지나면 다시 부를 수 있다
		clock.advance(Duration.ofSeconds(60));
		mockMvc.perform(fromIp(post("/api/v1/public/auth/refresh"), "10.0.0.1"))
				.andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not("RATE_LIMITED")));
	}

	@Test
	void 로그인_API는_회원당_1분_120회를_넘으면_429이고_이벤트_전송은_일반_한도에_넣지_않는다() throws Exception {
		Long userId = createUser();
		for (int i = 0; i < 120; i++) {
			mockMvc.perform(get("/api/v1/user/usage-quotas").requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId))
					.andExpect(status().isOk());
		}
		mockMvc.perform(get("/api/v1/user/usage-quotas").requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId))
				.andExpect(status().isTooManyRequests())
				.andExpect(header().exists("Retry-After"));
		// 일반 한도를 다 써도 이벤트 전송은 따로 센다
		postEvents(userId).andExpect(status().isAccepted());
		// 다른 회원은 막지 않는다
		mockMvc.perform(get("/api/v1/user/usage-quotas").requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, createUser()))
				.andExpect(status().isOk());
	}

	@Test
	void 이벤트_전송은_회원당_1분_30회를_넘으면_429이고_화면_API는_막지_않는다() throws Exception {
		Long userId = createUser();
		for (int i = 0; i < 30; i++) {
			postEvents(userId).andExpect(status().isAccepted());
		}
		postEvents(userId)
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("RATE_LIMITED"))
				.andExpect(header().exists("Retry-After"));
		// 이벤트 한도와 일반 한도는 따로라 화면 API는 계속 된다
		mockMvc.perform(get("/api/v1/user/usage-quotas").requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId))
				.andExpect(status().isOk());
		// 다른 회원의 이벤트 전송은 막지 않는다
		postEvents(createUser()).andExpect(status().isAccepted());
		// 1분이 지나면 다시 보낼 수 있다
		clock.advance(Duration.ofSeconds(60));
		postEvents(userId).andExpect(status().isAccepted());
	}

	private ResultActions postEvents(Long userId) throws Exception {
		return mockMvc.perform(post("/api/v1/user/events").requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId)
				.contentType(MediaType.APPLICATION_JSON).content("{\"events\":[]}"));
	}

	@Test
	void AI_생성은_회원당_1분_5회를_넘으면_429다() throws Exception {
		Long userId = createUser();
		// 냉장고가 비어 있고 재료 보충이 꺼져 있어 AI를 부르지 않고 422로 끝난다
		for (int i = 0; i < 5; i++) {
			mockMvc.perform(post("/api/v1/user/recipes/generate").requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId)
							.contentType(MediaType.APPLICATION_JSON).content("{\"mode\":\"QUICK\"}"))
					.andExpect(status().isUnprocessableContent());
		}
		mockMvc.perform(post("/api/v1/user/recipes/generate").requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId)
						.contentType(MediaType.APPLICATION_JSON).content("{\"mode\":\"QUICK\"}"))
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("RATE_LIMITED"));
		// 일반 조회는 따로 세므로 계속 된다
		mockMvc.perform(get("/api/v1/user/usage-quotas").requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId))
				.andExpect(status().isOk());
	}
}
