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
import java.util.stream.Collectors;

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
// 질문 12개를 한 번에 모두 보내야 하고, 한 회차에 한 번만 보낸다(#494).
class SatisfactionScoreApiTest extends IntegrationTestSupport {

	private static final String URL = "/api/v1/user/satisfaction-scores";

	private static final List<String> CODES = List.of("receipt_read", "receipt_amount", "receipt_fix",
			"receipt_fridge", "recipe_start", "recipe_fridge", "recipe_steps", "recipe_wait", "meal_setup",
			"meal_notice", "meal_fit", "meal_open");

	private Long tester;

	@BeforeEach
	void setUp() {
		tester = createUser(AuthProvider.TEST, "tester01");
		clock.setNow(ZonedDateTime.of(2026, 12, 2, 10, 0, 0, 0, MutableClock.ZONE));
	}

	/** 질문 12개 점수. receipt_read만 receiptRead점이고 나머지는 3점이다. */
	private static String answers(int receiptRead) {
		return answers(CODES, receiptRead);
	}

	private static String answers(List<String> codes, int receiptRead) {
		return codes.stream()
				.map(code -> "{\"questionCode\":\"" + code + "\",\"score\":"
						+ (code.equals("receipt_read") ? receiptRead : 3) + "}")
				.collect(Collectors.joining(",", "[", "]"));
	}

	private MockHttpServletRequestBuilder as(Long userId, MockHttpServletRequestBuilder builder) {
		return builder.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId);
	}

	private ResultActions save(Long userId, String answers) throws Exception {
		return saveBody(userId, "{ \"answers\": " + answers + " }");
	}

	/** 질문 12개(모두 3점)와 함께 후기를 보낸다. */
	private ResultActions saveReviews(Long userId, String reviews) throws Exception {
		return saveBody(userId, "{ \"answers\": " + answers(3) + ", \"reviews\": " + reviews + " }");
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
	void 질문_12개를_저장하면_질문_코드_순으로_돌려주고_조회에도_나온다() throws Exception {
		save(tester, answers(5))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.round").value(1))
				.andExpect(jsonPath("$.scores.length()").value(12))
				.andExpect(jsonPath("$.scores[0].questionCode").value("meal_fit"))
				.andExpect(jsonPath("$.scores[?(@.questionCode=='receipt_read')].score").value(5));

		mockMvc.perform(as(tester, get(URL)))
				.andExpect(jsonPath("$.scores.length()").value(12))
				.andExpect(jsonPath("$.scores[0].questionCode").value("meal_fit"));
		assertThat(rows()).hasSize(12);
	}

	@Test
	void 질문이_하나라도_빠지면_400이고_아무것도_저장하지_않는다() throws Exception {
		save(tester, answers(CODES.subList(0, 11), 3))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		save(tester, "[]").andExpect(status().isBadRequest());
		// 점수 없이 후기만 보내도 400이다
		saveBody(tester, """
				{ "reviews": [{"taskKey":"recipe","content":"후기"}] }
				""").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		saveBody(tester, "{}").andExpect(status().isBadRequest());

		assertThat(rows()).isEmpty();
		assertThat(reviewRows()).isEmpty();
	}

	@Test
	void 이번_회차에_이미_보냈으면_409로_거절하고_덮어쓰지_않는다() throws Exception {
		saveReviews(tester, """
				[{"taskKey":"recipe","content":"처음 후기"}]
				""").andExpect(status().isOk());

		clock.advance(Duration.ofMinutes(5));
		saveBody(tester, "{ \"answers\": " + answers(1) + ", \"reviews\": [{\"taskKey\":\"recipe\",\"content\":\"\"}] }")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("SATISFACTION_ALREADY_SUBMITTED"));

		assertThat(rows()).hasSize(12);
		assertThat(rows()).anySatisfy(row -> assertThat(row).containsEntry("question_code", "receipt_read")
				.containsEntry("score", 3));
		assertThat(reviewRows()).singleElement().satisfies(row -> assertThat(row).containsEntry("content", "처음 후기"));
	}

	@Test
	void 잘못된_요청은_이미_보냈어도_409보다_400이_먼저다() throws Exception {
		save(tester, answers(2)).andExpect(status().isOk());

		save(tester, answers(CODES.subList(0, 11), 3))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
	}

	@Test
	void 일차와_이차는_따로_저장된다() throws Exception {
		save(tester, answers(2)).andExpect(jsonPath("$.round").value(1));

		// 2차 시작일(12/7)부터는 2차다. 1차 점수는 그대로 남고 2차 조회에는 나오지 않는다. 2차는 새로 보낼 수 있다
		clock.setNow(ZonedDateTime.of(2026, 12, 7, 9, 0, 0, 0, MutableClock.ZONE));
		mockMvc.perform(as(tester, get(URL)))
				.andExpect(jsonPath("$.round").value(2))
				.andExpect(jsonPath("$.scores").isEmpty());
		save(tester, answers(5))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.round").value(2))
				.andExpect(jsonPath("$.scores[?(@.questionCode=='receipt_read')].score").value(5));

		assertThat(rows()).hasSize(24);
		assertThat(jdbcTemplate.queryForList(
				"SELECT score FROM test_satisfaction_scores WHERE question_code = 'receipt_read' ORDER BY round",
				Integer.class)).containsExactly(2, 5);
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
		save(tester, answers(1)).andExpect(status().isOk());
		save(other, answers(5)).andExpect(status().isOk());

		mockMvc.perform(as(tester, get(URL)))
				.andExpect(jsonPath("$.scores[?(@.questionCode=='receipt_read')].score").value(1));
		mockMvc.perform(as(other, get(URL)))
				.andExpect(jsonPath("$.scores[?(@.questionCode=='receipt_read')].score").value(5));
	}

	@Test
	void 테스트_계정이_아니면_NOT_FOUND다() throws Exception {
		Long normal = createUser();

		mockMvc.perform(as(normal, get(URL)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		save(normal, answers(3)).andExpect(status().isNotFound());
		assertThat(rows()).isEmpty();
	}

	@Test
	void 없는_질문_코드와_범위_밖_점수와_중복은_400이고_아무것도_저장하지_않는다() throws Exception {
		String all = answers(3);
		save(tester, all.replace("\"meal_open\"", "\"no_such_question\""))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		save(tester, answers(0)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		save(tester, answers(6)).andExpect(status().isBadRequest());
		save(tester, all.replace("\"meal_open\"", "\"receipt_read\""))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		save(tester, all.replace("{\"questionCode\":\"receipt_read\",\"score\":3}", "{\"questionCode\":\"receipt_read\"}"))
				.andExpect(status().isBadRequest());
		save(tester, all.replace("{\"questionCode\":\"receipt_read\",\"score\":3}",
				"{\"questionCode\":\"receipt_read\",\"score\":2.5}"))
				.andExpect(status().isBadRequest());

		assertThat(rows()).isEmpty();
	}

	@Test
	void 질문이_열두_개보다_많으면_400이다() throws Exception {
		String thirteen = answers(3).replace("]", ",{\"questionCode\":\"meal_open\",\"score\":3}]");
		save(tester, thirteen).andExpect(status().isBadRequest());
	}

	@Test
	void 점수는_이용_기록_이벤트로_남지_않는다() throws Exception {
		save(tester, answers(3)).andExpect(status().isOk());
		awaitEventWrites();

		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM events", Integer.class)).isZero();
	}

	@Test
	void users_행을_지우면_점수도_함께_지워진다() throws Exception {
		save(tester, answers(3)).andExpect(status().isOk());

		jdbcTemplate.update("DELETE FROM users WHERE id = ?", tester);

		assertThat(rows()).isEmpty();
	}

	@Test
	void 후기는_점수와_함께_저장하고_조회에_과제_키_순으로_나온다() throws Exception {
		saveReviews(tester, """
				[{"taskKey":"recipe","content":"결과가 빨리 나와서 좋았어요"},
				 {"taskKey":"meal","content":"알림이 늦게 왔어요"}]
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.round").value(1))
				.andExpect(jsonPath("$.scores.length()").value(12))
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
	void 빈_글이나_공백만_있는_후기는_저장하지_않는다() throws Exception {
		saveReviews(tester, """
				[{"taskKey":"recipe","content":"후기"},{"taskKey":"meal","content":"   "},
				 {"taskKey":"receipt","content":""}]
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.reviews.length()").value(1))
				.andExpect(jsonPath("$.reviews[0].taskKey").value("recipe"));

		assertThat(reviewRows()).hasSize(1);
		assertThat(rows()).hasSize(12);
	}

	@Test
	void 앞뒤_공백은_잘라서_저장하고_줄바꿈은_그대로_둔다() throws Exception {
		saveReviews(tester, """
				[{"taskKey":"recipe","content":"  첫 줄\\n둘째 줄  "}]
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.reviews[0].content").value("첫 줄\n둘째 줄"));
	}

	@Test
	void 후기는_500자까지_받고_501자는_400이다() throws Exception {
		Long other = createUser(AuthProvider.TEST, "tester02");
		saveReviews(other, "[{\"taskKey\":\"meal\",\"content\":\"" + "가".repeat(501) + "\"}]")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		assertThat(reviewRows()).isEmpty();

		saveReviews(tester, "[{\"taskKey\":\"recipe\",\"content\":\"" + "가".repeat(500) + "\"}]")
				.andExpect(status().isOk());
		assertThat(reviewRows()).hasSize(1);
	}

	@Test
	void 후기에_NUL_문자가_있으면_500이_아니라_400이다() throws Exception {
		saveReviews(tester, "[{\"taskKey\":\"recipe\",\"content\":\"가\\u0000나\"}]")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		assertThat(reviewRows()).isEmpty();
		assertThat(rows()).isEmpty();
	}

	@Test
	void 없는_과제_키와_중복_과제와_네_개_이상과_글_누락은_400이다() throws Exception {
		saveReviews(tester, """
				[{"taskKey":"unknown","content":"글"}]
				""").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		saveReviews(tester, """
				[{"taskKey":"recipe","content":"가"},{"taskKey":"recipe","content":"나"}]
				""").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		saveReviews(tester, """
				[{"taskKey":"recipe","content":"1"},{"taskKey":"receipt","content":"2"},
				 {"taskKey":"meal","content":"3"},{"taskKey":"meal","content":"4"}]
				""").andExpect(status().isBadRequest());
		saveReviews(tester, """
				[{"taskKey":"recipe"}]
				""").andExpect(status().isBadRequest());

		assertThat(reviewRows()).isEmpty();
		assertThat(rows()).isEmpty();
	}

	@Test
	void 점수가_잘못되면_같이_보낸_후기도_저장하지_않는다() throws Exception {
		saveBody(tester, "{ \"answers\": " + answers(9) + ", \"reviews\": [{\"taskKey\":\"recipe\",\"content\":\"후기\"}] }")
				.andExpect(status().isBadRequest());
		assertThat(reviewRows()).isEmpty();
		assertThat(rows()).isEmpty();
	}

	@Test
	void 후기도_회차와_계정별로_따로_저장된다() throws Exception {
		Long other = createUser(AuthProvider.TEST, "tester02");
		saveReviews(tester, """
				[{"taskKey":"recipe","content":"1차 후기"}]
				""").andExpect(jsonPath("$.round").value(1));
		saveReviews(other, """
				[{"taskKey":"recipe","content":"다른 테스터 후기"}]
				""").andExpect(status().isOk());

		mockMvc.perform(as(other, get(URL))).andExpect(jsonPath("$.reviews[0].content").value("다른 테스터 후기"));

		clock.setNow(ZonedDateTime.of(2026, 12, 7, 9, 0, 0, 0, MutableClock.ZONE));
		mockMvc.perform(as(tester, get(URL)))
				.andExpect(jsonPath("$.round").value(2))
				.andExpect(jsonPath("$.reviews").isEmpty());
		saveReviews(tester, """
				[{"taskKey":"recipe","content":"2차 후기"}]
				""").andExpect(jsonPath("$.reviews[0].content").value("2차 후기"));

		assertThat(reviewRows()).hasSize(3);
	}

	@Test
	void 테스트_계정이_아니면_후기도_NOT_FOUND다() throws Exception {
		Long normal = createUser();
		saveReviews(normal, """
				[{"taskKey":"recipe","content":"후기"}]
				""").andExpect(status().isNotFound());
		assertThat(reviewRows()).isEmpty();
	}

	@Test
	void 후기도_이용_기록_이벤트로_남지_않고_users_행을_지우면_함께_지워진다() throws Exception {
		saveReviews(tester, """
				[{"taskKey":"recipe","content":"후기"}]
				""").andExpect(status().isOk());
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM events", Integer.class)).isZero();

		jdbcTemplate.update("DELETE FROM users WHERE id = ?", tester);
		assertThat(reviewRows()).isEmpty();
	}
}
