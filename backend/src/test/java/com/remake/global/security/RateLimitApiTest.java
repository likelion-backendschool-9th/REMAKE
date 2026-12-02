package com.remake.global.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.support.IntegrationTestSupport;
import com.remake.support.MutableClock;

/**
 * 짧은 시간 과다 호출 제한(#444). 다른 통합 테스트는 끄고 여기서만 켠다.
 * 켜는 방법은 부모의 설정 spy에 enabled()를 stub하는 것이다. @TestPropertySource로 켜면 앱이 하나 더 뜬다.
 * 호출 수는 메모리에 남고 테스트마다 DB(회원 id)와 시계가 처음으로 돌아가므로, 테스트마다 시계를 다른 시간대로 옮겨 서로 섞이지 않게 한다.
 */
class RateLimitApiTest extends IntegrationTestSupport {

	@Autowired
	private MutableClock clock;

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
		clock.advance(Duration.ofHours(1));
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
	void 로그인_API는_회원당_1분_120회를_넘으면_429이고_이벤트_전송은_세지_않는다() throws Exception {
		clock.advance(Duration.ofHours(2));
		Long userId = createUser();
		for (int i = 0; i < 120; i++) {
			mockMvc.perform(get("/api/v1/user/usage-quotas").requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId))
					.andExpect(status().isOk());
		}
		mockMvc.perform(get("/api/v1/user/usage-quotas").requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId))
				.andExpect(status().isTooManyRequests())
				.andExpect(header().exists("Retry-After"));
		mockMvc.perform(post("/api/v1/user/events").requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId)
						.contentType(MediaType.APPLICATION_JSON).content("{\"events\":[]}"))
				.andExpect(result -> assertThat(result.getResponse().getStatus()).isNotEqualTo(429));
		// 다른 회원은 막지 않는다
		mockMvc.perform(get("/api/v1/user/usage-quotas").requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, createUser()))
				.andExpect(status().isOk());
	}

	@Test
	void AI_생성은_회원당_1분_5회를_넘으면_429다() throws Exception {
		clock.advance(Duration.ofHours(3));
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
