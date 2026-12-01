package com.remake.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.support.IntegrationTestSupport;
import com.remake.support.MutableClock;
import com.remake.user.domain.AuthProvider;

// 1·2차 테스트 만족도 점수(#441). 기본 시각 2026-03-04라 회차를 보려면 시계를 12/2, 12/7로 옮긴다.
class SatisfactionScoreApiTest extends IntegrationTestSupport {

	private static final String URL = "/api/v1/user/satisfaction-scores";

	private Long tester;

	@BeforeEach
	void setUp() {
		tester = createUser(AuthProvider.TEST, "tester01");
		clock.setNow(ZonedDateTime.of(2026, 12, 2, 10, 0, 0, 0, MutableClock.ZONE));
	}

	private MockHttpServletRequestBuilder as(Long userId, MockHttpServletRequestBuilder builder) {
		return builder.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId);
	}

	private ResultActions save(Long userId, String answers) throws Exception {
		return mockMvc.perform(as(userId, put(URL))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{ \"answers\": " + answers + " }"));
	}

	private List<Map<String, Object>> rows() {
		return jdbcTemplate.queryForList(
				"SELECT user_id, round, question_code, score FROM test_satisfaction_scores ORDER BY round, question_code");
	}

	@Test
	void 로그인하지_않으면_401이다() throws Exception {
		mockMvc.perform(get(URL)).andExpect(status().isUnauthorized());
		mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void 처음에는_저장한_점수가_없고_회차는_오늘_날짜로_정해진다() throws Exception {
		mockMvc.perform(as(tester, get(URL)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.round").value(1))
				.andExpect(jsonPath("$.scores").isEmpty());
	}

	@Test
	void 점수를_저장하면_질문_코드_순으로_돌려주고_조회에도_나온다() throws Exception {
		save(tester, """
				[{"questionCode":"recipe_wait","score":5},{"questionCode":"receipt_read","score":3}]
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.round").value(1))
				.andExpect(jsonPath("$.scores.length()").value(2))
				.andExpect(jsonPath("$.scores[0].questionCode").value("receipt_read"))
				.andExpect(jsonPath("$.scores[0].score").value(3))
				.andExpect(jsonPath("$.scores[1].questionCode").value("recipe_wait"))
				.andExpect(jsonPath("$.scores[1].score").value(5));

		mockMvc.perform(as(tester, get(URL)))
				.andExpect(jsonPath("$.scores.length()").value(2))
				.andExpect(jsonPath("$.scores[0].questionCode").value("receipt_read"));
		assertThat(rows()).hasSize(2);
	}

	@Test
	void 다시_보내면_보낸_질문만_덮어쓰고_나머지는_그대로_둔다() throws Exception {
		save(tester, """
				[{"questionCode":"receipt_read","score":2},{"questionCode":"meal_fit","score":4}]
				""").andExpect(status().isOk());

		clock.advance(Duration.ofMinutes(5));
		save(tester, """
				[{"questionCode":"receipt_read","score":5}]
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.scores.length()").value(2))
				.andExpect(jsonPath("$.scores[?(@.questionCode=='receipt_read')].score").value(5))
				.andExpect(jsonPath("$.scores[?(@.questionCode=='meal_fit')].score").value(4));

		assertThat(rows()).hasSize(2);
		// 덮어써도 생성 시각은 그대로, 수정 시각만 바뀐다
		Map<String, Object> times = jdbcTemplate.queryForMap(
				"SELECT created_at, updated_at FROM test_satisfaction_scores WHERE question_code = 'receipt_read'");
		assertThat(times.get("updated_at")).isNotEqualTo(times.get("created_at"));
	}

	@Test
	void 질문_12개를_모두_저장할_수_있다() throws Exception {
		String answers = """
				[{"questionCode":"receipt_read","score":1},{"questionCode":"receipt_amount","score":2},
				{"questionCode":"receipt_fix","score":3},{"questionCode":"receipt_fridge","score":4},
				{"questionCode":"recipe_start","score":5},{"questionCode":"recipe_fridge","score":1},
				{"questionCode":"recipe_steps","score":2},{"questionCode":"recipe_wait","score":3},
				{"questionCode":"meal_setup","score":4},{"questionCode":"meal_notice","score":5},
				{"questionCode":"meal_fit","score":1},{"questionCode":"meal_open","score":2}]
				""";
		save(tester, answers).andExpect(status().isOk()).andExpect(jsonPath("$.scores.length()").value(12));
		assertThat(rows()).hasSize(12);
	}

	@Test
	void 일차와_이차는_따로_저장된다() throws Exception {
		save(tester, """
				[{"questionCode":"receipt_read","score":2}]
				""").andExpect(jsonPath("$.round").value(1));

		// 2차 시작일(12/7)부터는 2차다. 1차 점수는 그대로 남고 2차 조회에는 나오지 않는다
		clock.setNow(ZonedDateTime.of(2026, 12, 7, 9, 0, 0, 0, MutableClock.ZONE));
		mockMvc.perform(as(tester, get(URL)))
				.andExpect(jsonPath("$.round").value(2))
				.andExpect(jsonPath("$.scores").isEmpty());
		save(tester, """
				[{"questionCode":"receipt_read","score":5}]
				""").andExpect(jsonPath("$.round").value(2))
				.andExpect(jsonPath("$.scores[0].score").value(5));

		assertThat(rows()).hasSize(2);
		assertThat(rows().get(0)).containsEntry("round", 1).containsEntry("score", 2);
		assertThat(rows().get(1)).containsEntry("round", 2).containsEntry("score", 5);
	}

	@Test
	void 이차_시작일_전날까지는_일차이고_시작일_0시부터_이차다() throws Exception {
		clock.setNow(ZonedDateTime.of(2026, 12, 6, 23, 59, 0, 0, MutableClock.ZONE));
		mockMvc.perform(as(tester, get(URL))).andExpect(jsonPath("$.round").value(1));
		clock.setNow(ZonedDateTime.of(2026, 12, 7, 0, 0, 0, 0, MutableClock.ZONE));
		mockMvc.perform(as(tester, get(URL))).andExpect(jsonPath("$.round").value(2));
	}

	@Test
	void 다른_테스터의_점수는_섞이지_않는다() throws Exception {
		Long other = createUser(AuthProvider.TEST, "tester02");
		save(tester, """
				[{"questionCode":"receipt_read","score":1}]
				""").andExpect(status().isOk());
		save(other, """
				[{"questionCode":"receipt_read","score":5}]
				""").andExpect(status().isOk());

		mockMvc.perform(as(tester, get(URL))).andExpect(jsonPath("$.scores[0].score").value(1));
		mockMvc.perform(as(other, get(URL))).andExpect(jsonPath("$.scores[0].score").value(5));
	}

	@Test
	void 테스트_계정이_아니면_NOT_FOUND다() throws Exception {
		Long normal = createUser();

		mockMvc.perform(as(normal, get(URL)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		save(normal, """
				[{"questionCode":"receipt_read","score":3}]
				""").andExpect(status().isNotFound());
		assertThat(rows()).isEmpty();
	}

	@Test
	void 없는_질문_코드와_범위_밖_점수와_중복은_400이고_아무것도_저장하지_않는다() throws Exception {
		save(tester, """
				[{"questionCode":"receipt_read","score":3},{"questionCode":"no_such_question","score":3}]
				""").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		save(tester, """
				[{"questionCode":"receipt_read","score":0}]
				""").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		save(tester, """
				[{"questionCode":"receipt_read","score":6}]
				""").andExpect(status().isBadRequest());
		save(tester, """
				[{"questionCode":"receipt_read","score":3},{"questionCode":"receipt_read","score":4}]
				""").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		save(tester, "[]").andExpect(status().isBadRequest());
		save(tester, """
				[{"questionCode":"receipt_read"}]
				""").andExpect(status().isBadRequest());
		save(tester, """
				[{"questionCode":"receipt_read","score":2.5}]
				""").andExpect(status().isBadRequest());

		assertThat(rows()).isEmpty();
	}

	@Test
	void 질문이_열두_개보다_많으면_400이다() throws Exception {
		String thirteen = "[" + "{\"questionCode\":\"receipt_read\",\"score\":3},".repeat(12)
				+ "{\"questionCode\":\"meal_open\",\"score\":3}]";
		save(tester, thirteen).andExpect(status().isBadRequest());
	}

	@Test
	void 점수는_이용_기록_이벤트로_남지_않는다() throws Exception {
		save(tester, """
				[{"questionCode":"receipt_read","score":3}]
				""").andExpect(status().isOk());
		awaitEventWrites();

		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM events", Integer.class)).isZero();
	}

	@Test
	void users_행을_지우면_점수도_함께_지워진다() throws Exception {
		save(tester, """
				[{"questionCode":"receipt_read","score":3}]
				""").andExpect(status().isOk());

		jdbcTemplate.update("DELETE FROM users WHERE id = ?", tester);

		assertThat(rows()).isEmpty();
	}
}
