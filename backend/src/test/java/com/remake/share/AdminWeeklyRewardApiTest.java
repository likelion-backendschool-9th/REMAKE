package com.remake.share;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.time.ZonedDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.remake.auth.application.port.out.JwtTokenPort;
import com.remake.global.config.AuthProperties;
import com.remake.quota.application.port.in.AdjustGenerationQuotaUseCase;
import com.remake.share.application.port.in.FinalizeWeeklyRankingUseCase;
import com.remake.support.IntegrationTestSupport;
import com.remake.support.MutableClock;
import com.remake.user.domain.UserRole;

import jakarta.servlet.http.Cookie;

class AdminWeeklyRewardApiTest extends IntegrationTestSupport {
	private static final String PATH = "/api/v1/admin/weekly-rewards";
	@Autowired private FinalizeWeeklyRankingUseCase settlement;
	@Autowired private AdjustGenerationQuotaUseCase adjustQuota;
	@Autowired private JwtTokenPort tokens;
	@Autowired private AuthProperties auth;
	private LocalDateTime end;
	private Long adminId;

	@BeforeEach
	void setUp() {
		// 2026-08-31(월) 0시: 지난주는 2026-08-24(월)~08-30(일)이다.
		clock.setNow(ZonedDateTime.of(2026, 8, 31, 0, 0, 0, 0, MutableClock.ZONE));
		end = LocalDateTime.now(clock);
		adminId = createAdmin();
	}

	@Test
	void 주를_생략하면_지난주_상위_세_개와_보상_결과를_준다() throws Exception {
		Long[] authors = {createUser(), createUser(), createUser(), createUser()};
		Long[] posts = new Long[4];
		for (int i = 0; i < 4; i++) {
			posts[i] = post(authors[i], "공유 글 " + (i + 1), end.minusDays(6).plusMinutes(i));
			// 1위 4건, 2위 3건, 3위 2건, 4위 1건
			for (int saves = 0; saves < 4 - i; saves++) {
				save(posts[i], createUser(), end.minusHours(1));
			}
		}
		settlement.finalizePreviousWeek();

		mockMvc.perform(get(PATH).cookie(adminCookie()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.week.weekStart").value("2026-08-24"))
				.andExpect(jsonPath("$.week.weekEnd").value("2026-08-30"))
				.andExpect(jsonPath("$.week.grantedAt").isNotEmpty())
				.andExpect(jsonPath("$.week.top", hasSize(3)))
				.andExpect(jsonPath("$.week.top[0].rank").value(1))
				.andExpect(jsonPath("$.week.top[0].sharedRecipeId").value(posts[0]))
				.andExpect(jsonPath("$.week.top[0].title").value("공유 글 1"))
				.andExpect(jsonPath("$.week.top[0].saveCount").value(4))
				.andExpect(jsonPath("$.week.top[0].authorId").value(authors[0]))
				.andExpect(jsonPath("$.week.top[0].reward").value(10))
				.andExpect(jsonPath("$.week.top[0].granted").value(true))
				.andExpect(jsonPath("$.week.top[1].reward").value(6))
				.andExpect(jsonPath("$.week.top[2].sharedRecipeId").value(posts[2]))
				.andExpect(jsonPath("$.week.top[2].reward").value(3))
				.andExpect(jsonPath("$.weeks", contains("2026-08-24")))
				.andExpect(jsonPath("$.history", hasSize(1)))
				.andExpect(jsonPath("$.history[0].weekStart").value("2026-08-24"))
				.andExpect(jsonPath("$.history[0].winners[0].rank").value(1))
				.andExpect(jsonPath("$.history[0].winners[0].userId").value(authors[0]))
				.andExpect(jsonPath("$.history[0].winners", hasSize(3)))
				.andExpect(jsonPath("$.history[0].totalReward").value(19));
	}

	@Test
	void 주를_고르면_그_주를_보여주고_주_목록과_이력은_최신순이다() throws Exception {
		Long firstAuthor = createUser();
		Long first = post(firstAuthor, "첫째 주 글", end.minusDays(6));
		save(first, createUser(), end.minusHours(1));
		settlement.finalizePreviousWeek();

		clock.setNow(ZonedDateTime.of(2026, 9, 7, 0, 0, 0, 0, MutableClock.ZONE));
		LocalDateTime nextEnd = LocalDateTime.now(clock);
		Long secondAuthor = createUser();
		Long second = post(secondAuthor, "둘째 주 글", nextEnd.minusDays(6));
		save(second, createUser(), nextEnd.minusHours(1));
		settlement.finalizePreviousWeek();

		mockMvc.perform(get(PATH).param("week", "2026-08-24").cookie(adminCookie()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.week.weekStart").value("2026-08-24"))
				.andExpect(jsonPath("$.week.top[0].sharedRecipeId").value(first))
				.andExpect(jsonPath("$.week.top[0].authorId").value(firstAuthor))
				.andExpect(jsonPath("$.weeks", contains("2026-08-31", "2026-08-24")))
				.andExpect(jsonPath("$.history[0].weekStart").value("2026-08-31"))
				.andExpect(jsonPath("$.history[1].weekStart").value("2026-08-24"));

		mockMvc.perform(get(PATH).cookie(adminCookie()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.week.weekStart").value("2026-08-31"))
				.andExpect(jsonPath("$.week.top[0].sharedRecipeId").value(second))
				.andExpect(jsonPath("$.week.top[0].authorId").value(secondAuthor));
	}

	@Test
	void 아직_확정하지_않은_주는_빈_순위와_지급_시각_없음으로_준다() throws Exception {
		mockMvc.perform(get(PATH).cookie(adminCookie()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.week.weekStart").value("2026-08-24"))
				.andExpect(jsonPath("$.week.top", empty()))
				.andExpect(jsonPath("$.week.grantedAt").value(nullValue()))
				.andExpect(jsonPath("$.weeks", empty()))
				.andExpect(jsonPath("$.history", empty()));

		mockMvc.perform(get(PATH).param("week", "2026-09-07").cookie(adminCookie()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.week.weekStart").value("2026-09-07"))
				.andExpect(jsonPath("$.week.weekEnd").value("2026-09-13"))
				.andExpect(jsonPath("$.week.top", empty()));
	}

	@Test
	void 순위가_없는_빈_주도_확정했으면_이력에_남는다() throws Exception {
		settlement.finalizePreviousWeek();

		mockMvc.perform(get(PATH).cookie(adminCookie()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.week.top", empty()))
				.andExpect(jsonPath("$.week.grantedAt").value(nullValue()))
				.andExpect(jsonPath("$.weeks", contains("2026-08-24")))
				.andExpect(jsonPath("$.history[0].weekStart").value("2026-08-24"))
				.andExpect(jsonPath("$.history[0].winners", empty()))
				.andExpect(jsonPath("$.history[0].totalReward").value(0));
	}

	@Test
	void 탈퇴한_작성자는_순위에_남지만_지급하지_않은_것으로_보인다() throws Exception {
		Long author = createUser();
		Long post = post(author, "탈퇴 작성자 글", end.minusDays(2));
		save(post, createUser(), end.minusHours(1));
		jdbcTemplate.update("UPDATE users SET deleted_at = ? WHERE id = ?", end.minusMinutes(1), author);
		settlement.finalizePreviousWeek();

		mockMvc.perform(get(PATH).cookie(adminCookie()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.week.top[0].sharedRecipeId").value(post))
				.andExpect(jsonPath("$.week.top[0].authorId").value(author))
				.andExpect(jsonPath("$.week.top[0].reward").value(10))
				.andExpect(jsonPath("$.week.top[0].granted").value(false))
				.andExpect(jsonPath("$.week.grantedAt").value(nullValue()))
				.andExpect(jsonPath("$.history[0].winners", empty()))
				.andExpect(jsonPath("$.history[0].totalReward").value(0));
	}

	@Test
	void 작성자가_삭제한_글도_확정_순위에는_제목_없이_남는다() throws Exception {
		Long post = post(createUser(), "곧 삭제할 글", end.minusDays(2));
		save(post, createUser(), end.minusHours(1));
		settlement.finalizePreviousWeek();
		jdbcTemplate.update("UPDATE shared_recipes SET status = 'DELETED', title = NULL, image_key = NULL WHERE id = ?",
				post);

		mockMvc.perform(get(PATH).cookie(adminCookie()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.week.top[0].rank").value(1))
				.andExpect(jsonPath("$.week.top[0].sharedRecipeId").value(post))
				.andExpect(jsonPath("$.week.top[0].title").value(nullValue()))
				.andExpect(jsonPath("$.week.top[0].granted").value(true))
				.andExpect(jsonPath("$.history[0].totalReward").value(10));
	}

	@Test
	void 운영자_조정_행은_보상_이력에_섞이지_않는다() throws Exception {
		Long author = createUser();
		Long post = post(author, "보상 글", end.minusDays(2));
		save(post, createUser(), end.minusHours(1));
		settlement.finalizePreviousWeek();
		adjustQuota.adjust(createAdmin(), author, 5, "시연 보상");

		mockMvc.perform(get(PATH).cookie(adminCookie()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.history[0].winners", hasSize(1)))
				.andExpect(jsonPath("$.history[0].totalReward").value(10));
	}

	@Test
	void 주_형식이_틀리거나_월요일이_아니면_400이다() throws Exception {
		for (String week : new String[] {"abc", "2026-13-01", "2026/08/24", "2026-08-25", "2026-08-30"}) {
			mockMvc.perform(get(PATH).param("week", week).cookie(adminCookie()))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		}
	}

	@Test
	void 운영자가_아니면_403_로그인하지_않으면_401이다() throws Exception {
		mockMvc.perform(get(PATH).cookie(cookie(createUser(), UserRole.USER)))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(get(PATH)).andExpect(status().isUnauthorized());
	}

	private Long createAdmin() {
		Long id = createUser();
		jdbcTemplate.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", id);
		return id;
	}

	/** 시계를 옮기면 토큰이 만료될 수 있어 요청마다 새로 발급한다. */
	private Cookie adminCookie() {
		return cookie(adminId, UserRole.ADMIN);
	}

	private Cookie cookie(Long user, UserRole role) {
		return new Cookie(auth.accessCookieName(), tokens.issueAccessToken(user, role));
	}

	private Long post(Long owner, String title, LocalDateTime sharedAt) {
		Long recipe = createRecipe(owner);
		return jdbcTemplate.queryForObject("""
				INSERT INTO shared_recipes (recipe_id, title, image_key, status, created_at, updated_at)
				VALUES (?, ?, 'reward-test.jpg', 'VISIBLE', ?, ?) RETURNING id
				""", Long.class, recipe, title, sharedAt, sharedAt);
	}

	private void save(Long post, Long user, LocalDateTime savedAt) {
		jdbcTemplate.update("""
				INSERT INTO saved_recipes (user_id, recipe_id, shared_recipe_id, saved_at)
				SELECT ?, recipe_id, id, ? FROM shared_recipes WHERE id = ?
				""", user, savedAt, post);
	}
}
