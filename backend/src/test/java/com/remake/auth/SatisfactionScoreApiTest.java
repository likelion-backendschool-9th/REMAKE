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

	private ResultActions saveBody(Long userId, String body) throws Exception {
		return mockMvc.perform(as(userId, put(URL)).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private List<Map<String, Object>> reviewRows() {
		return jdbcTemplate.queryForList(
				"SELECT user_id, round, task_key, content FROM test_satisfaction_reviews ORDER BY round, task_key");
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

	@Test
	void 후기는_점수와_함께_저장하고_조회에_과제_키_순으로_나온다() throws Exception {
		saveBody(tester, """
				{ "answers": [{"questionCode":"receipt_read","score":4}],
				  "reviews": [{"taskKey":"recipe","content":"결과가 빨리 나와서 좋았어요"},
				              {"taskKey":"meal","content":"알림이 늦게 왔어요"}] }
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.round").value(1))
				.andExpect(jsonPath("$.scores.length()").value(1))
				.andExpect(jsonPath("$.reviews.length()").value(2))
				.andExpect(jsonPath("$.reviews[0].taskKey").value("meal"))
				.andExpect(jsonPath("$.reviews[0].content").value("알림이 늦게 왔어요"))
				.andExpect(jsonPath("$.reviews[1].taskKey").value("recipe"));

		mockMvc.perform(as(tester, get(URL)))
				.andExpect(jsonPath("$.reviews.length()").value(2))
				.andExpect(jsonPath("$.reviews[1].content").value("결과가 빨리 나와서 좋았어요"));
		assertThat(reviewRows()).hasSize(2);
	}

	@Test
	void 점수_없이_후기만_보내도_저장된다() throws Exception {
		saveBody(tester, """
				{ "reviews": [{"taskKey":"receipt","content":"수량이 조금 달랐어요"}] }
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.scores").isEmpty())
				.andExpect(jsonPath("$.reviews[0].taskKey").value("receipt"));
		assertThat(rows()).isEmpty();
		assertThat(reviewRows()).hasSize(1);
	}

	@Test
	void 후기를_다시_보내면_덮어쓰고_빈_글을_보내면_그_과제의_후기를_지운다() throws Exception {
		saveBody(tester, """
				{ "reviews": [{"taskKey":"recipe","content":"처음 후기"},{"taskKey":"meal","content":"식단 후기"}] }
				""").andExpect(status().isOk());

		clock.advance(Duration.ofMinutes(5));
		saveBody(tester, """
				{ "reviews": [{"taskKey":"recipe","content":"고친 후기"},{"taskKey":"meal","content":"   "}] }
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.reviews.length()").value(1))
				.andExpect(jsonPath("$.reviews[0].taskKey").value("recipe"))
				.andExpect(jsonPath("$.reviews[0].content").value("고친 후기"));

		assertThat(reviewRows()).hasSize(1);
		Map<String, Object> times = jdbcTemplate.queryForMap(
				"SELECT created_at, updated_at FROM test_satisfaction_reviews WHERE task_key = 'recipe'");
		assertThat(times.get("updated_at")).isNotEqualTo(times.get("created_at"));
	}

	@Test
	void 후기를_비워서만_보내면_지울_후기가_없어도_저장_요청으로_받는다() throws Exception {
		saveBody(tester, """
				{ "reviews": [{"taskKey":"recipe","content":""}] }
				""").andExpect(status().isOk()).andExpect(jsonPath("$.reviews").isEmpty());
		assertThat(reviewRows()).isEmpty();
	}

	@Test
	void 앞뒤_공백은_잘라서_저장하고_줄바꿈은_그대로_둔다() throws Exception {
		saveBody(tester, """
				{ "reviews": [{"taskKey":"recipe","content":"  첫 줄\\n둘째 줄  "}] }
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.reviews[0].content").value("첫 줄\n둘째 줄"));
	}

	@Test
	void 후기는_500자까지_받고_501자는_400이다() throws Exception {
		saveBody(tester, "{ \"reviews\": [{\"taskKey\":\"recipe\",\"content\":\"" + "가".repeat(500) + "\"}] }")
				.andExpect(status().isOk());
		assertThat(reviewRows()).hasSize(1);

		saveBody(tester, "{ \"reviews\": [{\"taskKey\":\"meal\",\"content\":\"" + "가".repeat(501) + "\"}] }")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		assertThat(reviewRows()).hasSize(1);
	}

	@Test
	void 후기에_NUL_문자가_있으면_500이_아니라_400이다() throws Exception {
		saveBody(tester, "{ \"reviews\": [{\"taskKey\":\"recipe\",\"content\":\"가\\u0000나\"}] }")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		assertThat(reviewRows()).isEmpty();
	}

	@Test
	void 없는_과제_키와_중복_과제와_네_개_이상과_글_누락은_400이다() throws Exception {
		saveBody(tester, """
				{ "reviews": [{"taskKey":"unknown","content":"글"}] }
				""").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		saveBody(tester, """
				{ "reviews": [{"taskKey":"recipe","content":"가"},{"taskKey":"recipe","content":"나"}] }
				""").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		saveBody(tester, """
				{ "reviews": [{"taskKey":"recipe","content":"1"},{"taskKey":"receipt","content":"2"},
				              {"taskKey":"meal","content":"3"},{"taskKey":"meal","content":"4"}] }
				""").andExpect(status().isBadRequest());
		saveBody(tester, """
				{ "reviews": [{"taskKey":"recipe"}] }
				""").andExpect(status().isBadRequest());
		saveBody(tester, "{}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));

		assertThat(reviewRows()).isEmpty();
	}

	@Test
	void 점수가_잘못되면_같이_보낸_후기도_저장하지_않는다() throws Exception {
		saveBody(tester, """
				{ "answers": [{"questionCode":"no_such_question","score":3}],
				  "reviews": [{"taskKey":"recipe","content":"후기"}] }
				""").andExpect(status().isBadRequest());
		assertThat(reviewRows()).isEmpty();
		assertThat(rows()).isEmpty();
	}

	@Test
	void 후기도_회차와_계정별로_따로_저장된다() throws Exception {
		Long other = createUser(AuthProvider.TEST, "tester02");
		saveBody(tester, """
				{ "reviews": [{"taskKey":"recipe","content":"1차 후기"}] }
				""").andExpect(jsonPath("$.round").value(1));
		saveBody(other, """
				{ "reviews": [{"taskKey":"recipe","content":"다른 테스터 후기"}] }
				""").andExpect(status().isOk());

		mockMvc.perform(as(other, get(URL))).andExpect(jsonPath("$.reviews[0].content").value("다른 테스터 후기"));

		clock.setNow(ZonedDateTime.of(2026, 12, 7, 9, 0, 0, 0, MutableClock.ZONE));
		mockMvc.perform(as(tester, get(URL)))
				.andExpect(jsonPath("$.round").value(2))
				.andExpect(jsonPath("$.reviews").isEmpty());
		saveBody(tester, """
				{ "reviews": [{"taskKey":"recipe","content":"2차 후기"}] }
				""").andExpect(jsonPath("$.reviews[0].content").value("2차 후기"));

		assertThat(reviewRows()).hasSize(3);
	}

	@Test
	void 테스트_계정이_아니면_후기도_NOT_FOUND다() throws Exception {
		Long normal = createUser();
		saveBody(normal, """
				{ "reviews": [{"taskKey":"recipe","content":"후기"}] }
				""").andExpect(status().isNotFound());
		assertThat(reviewRows()).isEmpty();
	}

	@Test
	void 후기도_이용_기록_이벤트로_남지_않고_users_행을_지우면_함께_지워진다() throws Exception {
		saveBody(tester, """
				{ "reviews": [{"taskKey":"recipe","content":"후기"}] }
				""").andExpect(status().isOk());
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM events", Integer.class)).isZero();

		jdbcTemplate.update("DELETE FROM users WHERE id = ?", tester);
		assertThat(reviewRows()).isEmpty();
	}
}
