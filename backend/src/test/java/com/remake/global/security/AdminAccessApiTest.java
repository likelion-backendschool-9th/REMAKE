package com.remake.global.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.remake.auth.application.port.out.JwtTokenPort;
import com.remake.support.IntegrationTestSupport;
import com.remake.user.domain.UserRole;

import jakarta.servlet.http.Cookie;

/**
 * {@code /api/v1/admin/**}의 접근 제어(#84). 어드민 API 61~71은 아직 없어서 권한 게이트만 확인한다.
 * 어드민 API가 생기면 아래 "없는 경로" 대신 실제 엔드포인트로 바꾼다.
 */
class AdminAccessApiTest extends IntegrationTestSupport {

	private static final String ADMIN_PATH = "/api/v1/admin/access-check";

	@Autowired
	private JwtTokenPort jwtTokens;

	@Test
	void ADMIN_권한이면_어드민_경로의_권한_게이트를_통과한다() throws Exception {
		Long adminId = createUser();
		// 로그인 때 토큰 역할은 DB 역할에서 오므로, 테스트 회원도 DB에서 ADMIN으로 맞춘다(users.role = ADMIN 기준).
		jdbcTemplate.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", adminId);
		Cookie access = new Cookie("ACCESS_TOKEN", jwtTokens.issueAccessToken(adminId, UserRole.ADMIN));

		// 권한 게이트를 통과했으므로 403이 아니다. 아직 이 경로에 핸들러가 없어 404가 나온다.
		mockMvc.perform(get(ADMIN_PATH).cookie(access))
				.andExpect(status().isNotFound());
	}

	@Test
	void 일반_USER_권한이면_어드민_경로는_403_FORBIDDEN이다() throws Exception {
		Long userId = createUser();
		Cookie access = new Cookie("ACCESS_TOKEN", jwtTokens.issueAccessToken(userId, UserRole.USER));

		mockMvc.perform(get(ADMIN_PATH).cookie(access))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void 쿠키_없이_어드민_경로를_부르면_401_UNAUTHORIZED이다() throws Exception {
		mockMvc.perform(get(ADMIN_PATH))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}
}
