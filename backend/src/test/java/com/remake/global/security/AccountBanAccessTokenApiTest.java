package com.remake.global.security;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import com.remake.auth.application.port.out.JwtTokenPort;
import com.remake.auth.domain.SocialProfile;
import com.remake.share.application.port.in.PublishSharedRecipeUseCase;
import com.remake.share.application.port.in.SharedRecipePhotoUpload;
import com.remake.support.IntegrationTestSupport;
import com.remake.user.domain.AuthProvider;
import com.remake.user.domain.UserRole;

import jakarta.servlet.http.Cookie;

/** #448 제안 A: 계정 정지 중 이미 발급된 액세스 토큰으로 보호 API를 호출하면 ACCOUNT_SUSPENDED다. */
class AccountBanAccessTokenApiTest extends IntegrationTestSupport {
	private static final byte[] JPEG = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, 1};
	private static final String USER_API = "/api/v1/user/ingredient-categories";

	@Autowired private JwtTokenPort jwtTokens;
	@Autowired private PublishSharedRecipeUseCase publish;

	private void accountBan(Long userId, LocalDateTime endsAt) {
		Long author = createUser();
		Long post = publish.publish(author, createRecipe(author), "제재 글", new SharedRecipePhotoUpload(
				"image/jpeg", JPEG.length, () -> new ByteArrayInputStream(JPEG)));
		LocalDateTime startsAt = LocalDateTime.now(clock);
		jdbcTemplate.update("""
				INSERT INTO user_sanctions (user_id, shared_recipe_id, level, type, starts_at, ends_at, admin_id, created_at)
				VALUES (?, ?, 3, 'ACCOUNT_BAN', ?, ?, ?, ?)
				""", userId, post, Timestamp.valueOf(startsAt),
				endsAt == null ? null : Timestamp.valueOf(endsAt), createUser(), Timestamp.valueOf(startsAt));
	}

	private void shareBan(Long userId) {
		Long author = createUser();
		Long post = publish.publish(author, createRecipe(author), "제재 글", new SharedRecipePhotoUpload(
				"image/jpeg", JPEG.length, () -> new ByteArrayInputStream(JPEG)));
		LocalDateTime startsAt = LocalDateTime.now(clock);
		jdbcTemplate.update("""
				INSERT INTO user_sanctions (user_id, shared_recipe_id, level, type, starts_at, ends_at, admin_id, created_at)
				VALUES (?, ?, 1, 'SHARE_BAN', ?, ?, ?, ?)
				""", userId, post, Timestamp.valueOf(startsAt),
				Timestamp.valueOf(startsAt.plusDays(7)), createUser(), Timestamp.valueOf(startsAt));
	}

	private Cookie accessCookie(Long userId) {
		return new Cookie("ACCESS_TOKEN", jwtTokens.issueAccessToken(userId, UserRole.USER));
	}

	@Test
	void 계정_정지_중에는_이미_발급된_액세스_토큰으로_보호_API를_호출할_수_없다() throws Exception {
		Long user = createUser();
		Cookie access = accessCookie(user);
		accountBan(user, LocalDateTime.now(clock).plusDays(30));

		mockMvc.perform(get(USER_API).cookie(access))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
	}

	@Test
	void 계정_정지_기간이_끝나면_같은_액세스_토큰으로_다시_통과한다() throws Exception {
		Long user = createUser();
		Cookie access = accessCookie(user);
		// 액세스 토큰 TTL(30분) 안에서 제재만 끝나게 한다. 30일을 넘기면 토큰이 먼저 만료된다.
		accountBan(user, LocalDateTime.now(clock).plusMinutes(10));

		mockMvc.perform(get(USER_API).cookie(access))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));

		clock.advance(Duration.ofMinutes(11));
		mockMvc.perform(get(USER_API).cookie(access))
				.andExpect(status().isOk());
	}

	@Test
	void 공유_정지만_있으면_다른_보호_API는_막지_않는다() throws Exception {
		Long user = createUser();
		Cookie access = accessCookie(user);
		shareBan(user);

		mockMvc.perform(get(USER_API).cookie(access))
				.andExpect(status().isOk());
	}

	@Test
	void 정지_회원_쿠키가_남아_있어도_다른_계정_공개_로그인은_된다() throws Exception {
		Long suspended = createUser();
		Cookie suspendedAccess = accessCookie(suspended);
		accountBan(suspended, LocalDateTime.now(clock).plusDays(30));

		when(socialOAuthAdapter.exchange(eq(AuthProvider.KAKAO), eq("other-code"),
				eq("http://localhost:3000/callback"), isNull()))
				.thenReturn(new SocialProfile(AuthProvider.KAKAO, "kakao-other", "other@example.com"));

		mockMvc.perform(post("/api/v1/public/auth/oauth/kakao")
						.cookie(suspendedAccess)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "code": "other-code", "redirectUri": "http://localhost:3000/callback" }
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.onboardingCompleted").value(false));
	}

	@Test
	void 계정_정지_중에도_로그아웃은_허용한다() throws Exception {
		Long user = createUser();
		Cookie access = accessCookie(user);
		accountBan(user, LocalDateTime.now(clock).plusDays(30));

		mockMvc.perform(post("/api/v1/user/auth/logout").cookie(access))
				.andExpect(status().isNoContent());
	}

	@Test
	void 계정_정지_중에도_구독_해지_경로는_허용한다() throws Exception {
		Long user = createUser();
		Cookie access = accessCookie(user);
		accountBan(user, LocalDateTime.now(clock).plusDays(30));

		mockMvc.perform(post("/api/v1/user/subscription/cancel").cookie(access))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("SUBSCRIPTION_NOT_FOUND"));
	}

	@Test
	void 계정_정지_중에도_구독_환불_경로는_허용한다() throws Exception {
		Long user = createUser();
		Cookie access = accessCookie(user);
		accountBan(user, LocalDateTime.now(clock).plusDays(30));

		mockMvc.perform(post("/api/v1/user/subscription/refund").cookie(access))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("SUBSCRIPTION_NOT_FOUND"));
	}

	@Test
	void 계정_정지_중에도_탈퇴_코드_발송_경로는_허용한다() throws Exception {
		Long user = createUser();
		Cookie access = accessCookie(user);
		accountBan(user, LocalDateTime.now(clock).plusDays(30));

		// 이메일이 없는 테스트 회원 → 비즈니스 오류. 필터가 ACCOUNT_SUSPENDED로 막지 않으면 된다.
		mockMvc.perform(post("/api/v1/user/account/deletion-code").cookie(access))
				.andExpect(status().isUnprocessableEntity())
				.andExpect(jsonPath("$.code").value("ACCOUNT_EMAIL_MISSING"));
	}

	@Test
	void 계정_정지_중에도_탈퇴_경로는_허용한다() throws Exception {
		Long user = createUser();
		Cookie access = accessCookie(user);
		accountBan(user, LocalDateTime.now(clock).plusDays(30));

		mockMvc.perform(post("/api/v1/user/account/deletion")
						.cookie(access)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "method": "EMAIL_CODE", "code": "000000" }
								"""))
				.andExpect(result -> {
					String body = result.getResponse().getContentAsString();
					org.assertj.core.api.Assertions.assertThat(body).doesNotContain("ACCOUNT_SUSPENDED");
					org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus()).isNotEqualTo(403);
				});
	}

	@Test
	void 계정_정지_중에도_소유_공유_글_삭제는_허용한다() throws Exception {
		Long user = createUser();
		Cookie access = accessCookie(user);
		Long postId = publish.publish(user, createRecipe(user), "내 글", new SharedRecipePhotoUpload(
				"image/jpeg", JPEG.length, () -> new ByteArrayInputStream(JPEG)));
		accountBan(user, LocalDateTime.now(clock).plusDays(30));

		mockMvc.perform(delete("/api/v1/user/shared-recipes/" + postId).cookie(access))
				.andExpect(status().isNoContent());
	}
}
