package com.remake.share;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import com.remake.auth.domain.SocialProfile;
import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.share.application.port.in.PublishSharedRecipeUseCase;
import com.remake.share.application.port.in.SharedRecipePhotoUpload;
import com.remake.support.IntegrationTestSupport;
import com.remake.user.domain.AuthProvider;

import jakarta.servlet.http.Cookie;

/** #231: 제재(user_sanctions)가 공유 게시(공유 정지)와 로그인·토큰 갱신(계정 정지)을 실제로 막는지 확인한다. */
class UserSanctionEnforcementApiTest extends IntegrationTestSupport {
	private static final String SHARE_URL = "/api/v1/user/shared-recipes";
	private static final String LOGIN_URL = "/api/v1/public/auth/oauth/kakao";
	private static final String LOGIN_BODY = """
			{ "code": "c", "redirectUri": "http://localhost:3000/cb" }
			""";
	private static final byte[] JPEG = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, 1};

	@Autowired private PublishSharedRecipeUseCase publish;
	/** 제재의 근거가 될 공유 글을 다른 회원 이름으로 하나 만들어 두고, 그 글을 근거로 제재 행을 넣는다. */
	private void sanction(Long userId, int level, LocalDateTime endsAt) {
		Long author = createUser();
		Long post = publish.publish(author, createRecipe(author), "제재 글", new SharedRecipePhotoUpload(
				"image/jpeg", JPEG.length, () -> new ByteArrayInputStream(JPEG)));
		String type = level <= 2 ? "SHARE_BAN" : "ACCOUNT_BAN";
		LocalDateTime startsAt = LocalDateTime.now(clock);
		jdbcTemplate.update("""
				INSERT INTO user_sanctions (user_id, shared_recipe_id, level, type, starts_at, ends_at, admin_id, created_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?)
				""", userId, post, level, type, Timestamp.valueOf(startsAt),
				endsAt == null ? null : Timestamp.valueOf(endsAt), createUser(), Timestamp.valueOf(startsAt));
		if ("ACCOUNT_BAN".equals(type)) {
			evictAccountBanCache(userId);
		}
	}

	private int publishStatus(Long userId, Long recipeId) throws Exception {
		MockMultipartHttpServletRequestBuilder request = multipart(SHARE_URL)
				.file(new MockMultipartFile("payload", "", "application/json",
						("{\"recipeId\":" + recipeId + ",\"title\":\"제목\"}").getBytes(StandardCharsets.UTF_8)))
				.file(new MockMultipartFile("image", "a.jpg", "image/jpeg", JPEG));
		return mockMvc.perform(request.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId))
				.andReturn().getResponse().getStatus();
	}

	private MockHttpServletResponse login(int expectedStatus) throws Exception {
		return mockMvc.perform(post(LOGIN_URL).contentType(MediaType.APPLICATION_JSON).content(LOGIN_BODY))
				.andExpect(status().is(expectedStatus)).andReturn().getResponse();
	}

	private Long loginOnce() throws Exception {
		when(socialOAuthAdapter.exchange(any(), any(), any(), any()))
				.thenReturn(new SocialProfile(AuthProvider.KAKAO, "kakao-sanction", null));
		login(200);
		return jdbcTemplate.queryForObject("SELECT id FROM users WHERE id = (SELECT max(id) FROM users)", Long.class);
	}

	@Test
	void 공유_정지_중에는_게시할_수_없고_기간이_끝나면_다시_올릴_수_있다() throws Exception {
		Long user = createUser();
		Long recipe = createRecipe(user);
		sanction(user, 1, LocalDateTime.now(clock).plusDays(7));
		long posts = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shared_recipes", Long.class);

		mockMvc.perform(multipart(SHARE_URL)
				.file(new MockMultipartFile("payload", "", "application/json",
						("{\"recipeId\":" + recipe + ",\"title\":\"제목\"}").getBytes(StandardCharsets.UTF_8)))
				.file(new MockMultipartFile("image", "a.jpg", "image/jpeg", JPEG))
				.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, user))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("SHARE_SUSPENDED"));
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shared_recipes", Long.class)).isEqualTo(posts);

		clock.advance(Duration.ofDays(7).plusMinutes(1));
		assertThat(publishStatus(user, recipe)).isEqualTo(201);
	}

	@Test
	void 계정_정지_중에는_이미_발급된_토큰으로도_공유_글을_올릴_수_없다() throws Exception {
		Long user = createUser();
		Long recipe = createRecipe(user);
		sanction(user, 3, LocalDateTime.now(clock).plusDays(30));
		long posts = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shared_recipes", Long.class);

		mockMvc.perform(multipart(SHARE_URL)
				.file(new MockMultipartFile("payload", "", "application/json",
						("{\"recipeId\":" + recipe + ",\"title\":\"제목\"}").getBytes(StandardCharsets.UTF_8)))
				.file(new MockMultipartFile("image", "a.jpg", "image/jpeg", JPEG))
				.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, user))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shared_recipes", Long.class)).isEqualTo(posts);

		clock.advance(Duration.ofDays(30).plusMinutes(1));
		assertThat(publishStatus(user, recipe)).isEqualTo(201);
	}

	@Test
	void 영구_정지는_시간이_지나도_공유_글을_올릴_수_없다() throws Exception {
		Long user = createUser();
		Long recipe = createRecipe(user);
		sanction(user, 4, null);

		clock.advance(Duration.ofDays(365));
		assertThat(publishStatus(user, recipe)).isEqualTo(403);
	}

	@Test
	void 공유_정지는_다른_회원의_게시를_막지_않는다() throws Exception {
		Long sanctioned = createUser();
		sanction(sanctioned, 1, LocalDateTime.now(clock).plusDays(7));
		Long other = createUser();

		assertThat(publishStatus(other, createRecipe(other))).isEqualTo(201);
	}

	@Test
	void 공유_정지_중이어도_로그인과_토큰_갱신은_된다() throws Exception {
		Long user = loginOnce();
		sanction(user, 1, LocalDateTime.now(clock).plusDays(7));

		MockHttpServletResponse response = login(200);
		mockMvc.perform(post("/api/v1/public/auth/refresh").cookie(response.getCookie("REFRESH_TOKEN")))
				.andExpect(status().isNoContent());
	}

	@Test
	void 계정_정지_중에는_로그인할_수_없고_토큰도_발급하지_않는다() throws Exception {
		Long user = loginOnce();
		sanction(user, 3, LocalDateTime.now(clock).plusDays(30));
		long refreshRows = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM refresh_tokens", Long.class);

		mockMvc.perform(post(LOGIN_URL).contentType(MediaType.APPLICATION_JSON).content(LOGIN_BODY))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"))
				.andExpect(jsonPath("$.message").value("이용이 제한된 계정입니다."));

		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM refresh_tokens", Long.class)).isEqualTo(refreshRows);
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT properties->>'error_code' FROM events WHERE event_name = 'login_failed'", String.class))
				.isEqualTo("ACCOUNT_SUSPENDED");
	}

	@Test
	void 계정_정지_기간이_끝나면_다시_로그인할_수_있다() throws Exception {
		Long user = loginOnce();
		sanction(user, 3, LocalDateTime.now(clock).plusDays(30));
		login(403);

		clock.advance(Duration.ofDays(30).plusMinutes(1));
		login(200);
	}

	@Test
	void 영구_정지는_시간이_지나도_로그인할_수_없다() throws Exception {
		Long user = loginOnce();
		sanction(user, 4, null);

		clock.advance(Duration.ofDays(365));
		login(403);
	}

	@Test
	void 계정_정지_중에는_토큰을_갱신할_수_없다() throws Exception {
		Long user = loginOnce();
		Cookie refresh = login(200).getCookie("REFRESH_TOKEN");
		sanction(user, 3, LocalDateTime.now(clock).plusDays(30));

		mockMvc.perform(post("/api/v1/public/auth/refresh").cookie(refresh))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
	}
}
