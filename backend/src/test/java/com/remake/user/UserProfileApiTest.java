package com.remake.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.support.IntegrationTestSupport;

class UserProfileApiTest extends IntegrationTestSupport {

	private Long me;

	@BeforeEach
	void setUpUser() {
		me = createUser();
	}

	private MockHttpServletRequestBuilder asMe(MockHttpServletRequestBuilder builder) {
		return builder.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, me);
	}

	@Test
	void 온보딩_저장과_프로필_조회_그리고_이벤트를_남긴다() throws Exception {
		mockMvc.perform(asMe(get("/api/v1/user/profile")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.userId").value(me))
				.andExpect(jsonPath("$.provider").value("KAKAO"))
				.andExpect(jsonPath("$.role").value("USER"))
				.andExpect(jsonPath("$.plan").value("BASIC"))
				.andExpect(jsonPath("$.householdSize").doesNotExist())
				.andExpect(jsonPath("$.excludedIngredientCount").value(0))
				.andExpect(jsonPath("$.recipeSupplementEnabled").value(false))
				.andExpect(jsonPath("$.notificationEnabled").doesNotExist())
				.andExpect(jsonPath("$.onboardingCompleted").value(false));

		mockMvc.perform(asMe(put("/api/v1/user/onboarding"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "householdSize": 2, "allergenCodes": ["EGG", "MILK"] }
								"""))
				.andExpect(status().isNoContent());

		mockMvc.perform(asMe(get("/api/v1/user/profile")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.householdSize").value(2))
				.andExpect(jsonPath("$.excludedIngredientCount").value(2))
				.andExpect(jsonPath("$.onboardingCompleted").value(true));

		mockMvc.perform(asMe(get("/api/v1/user/excluded-ingredients")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.allergenCodes.length()").value(2))
				.andExpect(jsonPath("$.allergenCodes[0]").value("EGG"))
				.andExpect(jsonPath("$.allergenCodes[1]").value("MILK"));

		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'onboarding_completed'", Integer.class)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT properties->>'excluded_count' FROM events WHERE event_name = 'onboarding_completed'",
				String.class)).isEqualTo("2");
	}

	@Test
	void 온보딩_알레르기_0개도_저장된다() throws Exception {
		mockMvc.perform(asMe(put("/api/v1/user/onboarding"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "householdSize": 1, "allergenCodes": [] }
								"""))
				.andExpect(status().isNoContent());

		mockMvc.perform(asMe(get("/api/v1/user/profile")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.excludedIngredientCount").value(0))
				.andExpect(jsonPath("$.onboardingCompleted").value(true));

		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT properties->>'excluded_count' FROM events WHERE event_name = 'onboarding_completed'",
				String.class)).isEqualTo("0");
	}

	@Test
	void 온보딩을_마친_뒤_다시_보내면_INVALID_INPUT이고_저장_값은_그대로다() throws Exception {
		mockMvc.perform(asMe(put("/api/v1/user/onboarding"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "householdSize": 1, "allergenCodes": [] }
								"""))
				.andExpect(status().isNoContent());

		// 온보딩은 첫 로그인에만 한다(#443). 다시 보내면 500이 아니라 400이고 아무것도 바꾸지 않는다
		mockMvc.perform(asMe(put("/api/v1/user/onboarding"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "householdSize": 3, "allergenCodes": ["PEANUT"] }
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));

		mockMvc.perform(asMe(get("/api/v1/user/profile")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.householdSize").value(1))
				.andExpect(jsonPath("$.excludedIngredientCount").value(0))
				.andExpect(jsonPath("$.onboardingCompleted").value(true));
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'onboarding_completed' AND user_id = ?", Integer.class,
				me)).isEqualTo(1);
	}

	@Test
	void 가구원_수_범위와_모르는_알레르기_코드는_INVALID_INPUT이다() throws Exception {
		mockMvc.perform(asMe(put("/api/v1/user/onboarding"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "householdSize": 0, "allergenCodes": [] }
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));

		mockMvc.perform(asMe(put("/api/v1/user/onboarding"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "householdSize": 2, "allergenCodes": ["UNKNOWN_FOOD"] }
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
	}

	@Test
	void 온보딩을_동시에_두_번_보내면_한_번만_저장되고_나머지는_INVALID_INPUT이다() throws Exception {
		var statuses = sendWhileUserRowLocked(me, 2, () -> mockMvc.perform(asMe(put("/api/v1/user/onboarding"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "householdSize": 3, "allergenCodes": ["EGG", "MILK"] }
								"""))
				.andReturn().getResponse().getStatus());

		// 500 없이 하나는 저장(204), 늦은 하나는 이미 완료된 회원이라 400
		assertThat(statuses).containsExactlyInAnyOrder(204, 400);
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM user_excluded_ingredients WHERE user_id = ?",
				Integer.class, me)).isEqualTo(2);
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'onboarding_completed' AND user_id = ?", Integer.class,
				me)).isEqualTo(1);
	}

	@Test
	void 온보딩_가구원_수가_소수나_문자열이면_잘라_넣지_않고_INVALID_INPUT이다() throws Exception {
		for (String householdSize : new String[] { "2.5", "2.0", "\"3\"" }) {
			mockMvc.perform(asMe(put("/api/v1/user/onboarding"))
							.contentType(MediaType.APPLICATION_JSON)
							.content("""
									{ "householdSize": %s, "allergenCodes": [] }
									""".formatted(householdSize)))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		}

		mockMvc.perform(asMe(get("/api/v1/user/profile")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.householdSize").doesNotExist())
				.andExpect(jsonPath("$.onboardingCompleted").value(false));
	}

	@Test
	void 설정_가구원_수가_소수면_INVALID_INPUT이고_값은_그대로다() throws Exception {
		mockMvc.perform(asMe(put("/api/v1/user/onboarding"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "householdSize": 2, "allergenCodes": [] }
								"""))
				.andExpect(status().isNoContent());

		mockMvc.perform(asMe(patch("/api/v1/user/profile"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "householdSize": 3.7 }
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));

		// 정수와 null(보내지 않은 것과 같음)은 지금처럼 받는다. 없앤 notificationEnabled(PR #702 리뷰)는 모르는 필드로 무시한다
		mockMvc.perform(asMe(patch("/api/v1/user/profile"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "householdSize": null, "notificationEnabled": false }
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.householdSize").value(2))
				.andExpect(jsonPath("$.notificationEnabled").doesNotExist());
		assertThat(jdbcTemplate.queryForObject(
				"SELECT notification_enabled FROM users WHERE id = ?", Boolean.class, me)).isTrue();
		mockMvc.perform(asMe(patch("/api/v1/user/profile"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "householdSize": 50 }
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.householdSize").value(50));
	}

	@Test
	void 프로필_부분_수정과_제외_재료_교체() throws Exception {
		mockMvc.perform(asMe(put("/api/v1/user/onboarding"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "householdSize": 2, "allergenCodes": ["EGG"] }
								"""))
				.andExpect(status().isNoContent());

		mockMvc.perform(asMe(patch("/api/v1/user/profile"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "recipeSupplementEnabled": true }
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.role").value("USER"))
				.andExpect(jsonPath("$.householdSize").value(2))
				.andExpect(jsonPath("$.recipeSupplementEnabled").value(true));

		mockMvc.perform(asMe(put("/api/v1/user/excluded-ingredients"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "allergenCodes": ["PEANUT", "WHEAT"] }
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.allergenCodes.length()").value(2));

		mockMvc.perform(asMe(put("/api/v1/user/excluded-ingredients"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "allergenCodes": [] }
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.allergenCodes.length()").value(0));

		mockMvc.perform(asMe(get("/api/v1/user/profile")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.excludedIngredientCount").value(0));
	}

	@Test
	void ADMIN_회원의_프로필_조회와_수정_응답에_role이_ADMIN이다() throws Exception {
		jdbcTemplate.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", me);

		mockMvc.perform(asMe(get("/api/v1/user/profile")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.role").value("ADMIN"));

		mockMvc.perform(asMe(patch("/api/v1/user/profile"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "recipeSupplementEnabled": true }
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.role").value("ADMIN"))
				.andExpect(jsonPath("$.recipeSupplementEnabled").value(true));
	}
}
