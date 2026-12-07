package com.remake.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;

import com.remake.auth.domain.TestAccountFridgeSeed;
import com.remake.support.IntegrationTestSupport;

import jakarta.servlet.http.Cookie;

// 1·2차 테스트용 고정 계정 로그인(POST /api/v1/public/auth/test-account). 비밀번호는 application-test.yml 값이다.
class TestAccountLoginApiTest extends IntegrationTestSupport {

	private static final String URL = "/api/v1/public/auth/test-account";
	private static final String PASSCODE = "test-account-passcode-for-tests";

	private ResultActions login(String loginId, String passcode) throws Exception {
		return mockMvc.perform(post(URL)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{ "loginId": "%s", "passcode": "%s" }
						""".formatted(loginId, passcode)));
	}

	private int countEvents(String eventName) {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM events WHERE event_name = ?", Integer.class, eventName);
	}

	@Test
	void 처음_로그인하면_계정을_만들고_요금제_온보딩_냉장고_재료를_정해_둔다() throws Exception {
		MockHttpServletResponse response = login("tester06", PASSCODE)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.onboardingCompleted").value(true))
				.andExpect(cookie().exists("ACCESS_TOKEN"))
				.andExpect(cookie().httpOnly("ACCESS_TOKEN", true))
				.andExpect(cookie().exists("REFRESH_TOKEN"))
				.andReturn()
				.getResponse();

		Map<String, Object> user = jdbcTemplate.queryForMap(
				"SELECT id, provider, provider_user_id, plan, household_size, onboarding_completed FROM users");
		assertThat(user).containsEntry("provider", "TEST")
				.containsEntry("provider_user_id", "tester06")
				.containsEntry("plan", "PREMIUM")
				.containsEntry("household_size", 2)
				.containsEntry("onboarding_completed", true);
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM user_excluded_ingredients", Integer.class))
				.isZero();

		// 냉장고 시드 15개. 단위는 재료 사전 값이고, 산 것이 아니라 직접 등록 지출이 없다
		Map<String, String> units = new HashMap<>();
		jdbcTemplate.query("SELECT name, unit FROM ingredients", rs -> {
			units.put(rs.getString("name"), rs.getString("unit"));
		});
		assertThat(units).hasSize(TestAccountFridgeSeed.ITEMS.size())
				.containsEntry("돼지고기", "G")
				.containsEntry("대파", "BUNCH")
				.containsEntry("달걀", "EA")
				.containsEntry("김치", "G")
				.containsEntry("식용유", "ML");
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM manual_ingredient_expenses", Integer.class))
				.isZero();

		Cookie access = response.getCookie("ACCESS_TOKEN");
		mockMvc.perform(get("/api/v1/user/profile").cookie(access))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.provider").value("TEST"));

		awaitEventWrites();
		assertThat(countEvents("signup_completed")).isEqualTo(1);
		assertThat(countEvents("login_succeeded")).isEqualTo(1);
		assertThat(countEvents("onboarding_completed")).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT properties->>'provider' FROM events WHERE event_name = 'login_succeeded'", String.class))
				.isEqualTo("test");
		// 시드 재료의 ingredient_added는 is_seed=true라 실제 지표에서 빠진다. 로그인·온보딩은 사용자 행동이라 시드가 아니다
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'ingredient_added' AND is_seed", Integer.class))
				.isEqualTo(TestAccountFridgeSeed.ITEMS.size());
		// 임박 시드 재료(두부 D-1·돼지고기 D-2·애호박 D-3)는 로그인 직후 임박 알림이 바로 생기고(#621), 그 notification_sent도 시드다
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM notifications WHERE type = 'EXPIRY_SOON'", Integer.class))
				.isEqualTo(3);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE is_seed AND event_name = 'notification_sent'", Integer.class))
				.isEqualTo(3);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE is_seed AND event_name NOT IN ('ingredient_added', 'notification_sent')",
				Integer.class))
				.isZero();
	}

	@Test
	void 다시_로그인하면_같은_계정이고_가입_온보딩_이벤트가_다시_남지_않는다() throws Exception {
		login("tester01", PASSCODE).andExpect(status().isOk());
		awaitEventWrites();
		login("tester01", PASSCODE)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.onboardingCompleted").value(true));
		awaitEventWrites();

		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users", Integer.class)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM refresh_tokens", Integer.class)).isEqualTo(2);
		assertThat(countEvents("signup_completed")).isEqualTo(1);
		assertThat(countEvents("onboarding_completed")).isEqualTo(1);
		assertThat(countEvents("login_succeeded")).isEqualTo(2);
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM ingredients", Integer.class))
				.isEqualTo(TestAccountFridgeSeed.ITEMS.size());
	}

	@Test
	void 일반인_예비_계정도_같은_조건으로_만든다() throws Exception {
		login("tester20", PASSCODE).andExpect(status().isOk());
		login("tester24", PASSCODE).andExpect(status().isOk());

		assertThat(jdbcTemplate.queryForList("SELECT DISTINCT plan FROM users", String.class)).containsExactly("PREMIUM");
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM ingredients", Integer.class))
				.isEqualTo(TestAccountFridgeSeed.ITEMS.size() * 2);
	}

	@Test
	void 비밀번호가_틀리면_OAUTH_FAILED이고_계정을_만들지_않는다() throws Exception {
		login("tester01", "wrong-passcode-wrong-passcode")
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("OAUTH_FAILED"))
				.andExpect(cookie().doesNotExist("ACCESS_TOKEN"));

		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users", Integer.class)).isZero();
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT properties->>'error_code' FROM events WHERE event_name = 'login_failed'", String.class))
				.isEqualTo("OAUTH_FAILED");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT properties->>'provider' FROM events WHERE event_name = 'login_failed'", String.class))
				.isEqualTo("test");
	}

	@Test
	void 없는_아이디도_같은_OAUTH_FAILED다() throws Exception {
		login("tester25", PASSCODE)
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("OAUTH_FAILED"));

		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users", Integer.class)).isZero();
	}

	@Test
	void 아이디나_비밀번호가_비면_INVALID_INPUT이다() throws Exception {
		login("", PASSCODE)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
	}

	@Test
	void 소셜_로그인_path로는_테스트_계정을_쓸_수_없다() throws Exception {
		mockMvc.perform(post("/api/v1/public/auth/oauth/test")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "code": "tester01", "redirectUri": "http://localhost:3000/cb" }
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("OAUTH_PROVIDER_UNSUPPORTED"));
	}
}
