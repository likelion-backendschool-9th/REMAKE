package com.remake.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.support.IntegrationTestSupport;
import com.remake.support.MutableClock;
import com.remake.user.domain.AuthProvider;

// 1·2차 테스트 버그 신고(#460). 기본 시각 2026-03-04라 회차를 보려면 시계를 12/2, 12/7로 옮긴다.
class TestBugReportApiTest extends IntegrationTestSupport {

	private static final String URL = "/api/v1/user/test-bug-reports";

	private Long tester;

	@BeforeEach
	void setUp() {
		tester = createUser(AuthProvider.TEST, "tester01");
		clock.setNow(ZonedDateTime.of(2026, 12, 2, 10, 15, 30, 0, MutableClock.ZONE));
	}

	private ResultActions report(Long userId, String body) throws Exception {
		return mockMvc.perform(post(URL)
				.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId)
				.contentType(MediaType.APPLICATION_JSON)
				.content(body));
	}

	private ResultActions report(Long userId, String severity, String pagePath, String content) throws Exception {
		return report(userId, "{\"severity\":" + json(severity) + ",\"pagePath\":" + json(pagePath)
				+ ",\"content\":" + json(content) + "}");
	}

	private static String json(String value) {
		if (value == null) {
			return "null";
		}
		return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
				.replace("\u0000", "\\u0000") + "\"";
	}

	private List<Map<String, Object>> rows() {
		return jdbcTemplate.queryForList(
				"SELECT user_id, round, severity, page_path, content, created_at FROM test_bug_reports ORDER BY id");
	}

	@Test
	void 로그인하지_않으면_401이다() throws Exception {
		mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void 신고를_저장하면_201과_회차와_시각을_돌려준다() throws Exception {
		report(tester, "high", "/user/receipt/scan/result?from=upload", "  등록하기를 눌렀는데\n반응이 없어요  ")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNumber())
				.andExpect(jsonPath("$.round").value(1))
				.andExpect(jsonPath("$.createdAt").value("2026-12-02T10:15:30+09:00"));

		List<Map<String, Object>> rows = rows();
		assertThat(rows).hasSize(1);
		assertThat(rows.get(0))
				.containsEntry("user_id", tester)
				.containsEntry("round", 1)
				.containsEntry("severity", "high")
				.containsEntry("page_path", "/user/receipt/scan/result?from=upload")
				.containsEntry("content", "등록하기를 눌렀는데\n반응이 없어요");
	}

	@Test
	void 같은_신고를_두_번_보내면_두_행이_남는다() throws Exception {
		report(tester, "low", "/user/fridge", "글자가 잘려요").andExpect(status().isCreated());
		report(tester, "low", "/user/fridge", "글자가 잘려요").andExpect(status().isCreated());

		assertThat(rows()).hasSize(2);
	}

	@Test
	void 십이월_칠일부터는_2차로_저장한다() throws Exception {
		clock.setNow(ZonedDateTime.of(2026, 12, 7, 0, 0, 0, 0, MutableClock.ZONE));

		report(tester, "critical", "/user", "앱이 멈췄어요")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.round").value(2));
		assertThat(rows().get(0)).containsEntry("round", 2);
	}

	@Test
	void 네_단계_심각도를_모두_받는다() throws Exception {
		for (String severity : List.of("critical", "high", "medium", "low")) {
			report(tester, severity, "/user", "확인").andExpect(status().isCreated());
		}
		assertThat(rows()).extracting(row -> row.get("severity"))
				.containsExactly("critical", "high", "medium", "low");
	}

	@Test
	void 테스트_계정이_아니면_NOT_FOUND이고_저장하지_않는다() throws Exception {
		Long normal = createUser();

		report(normal, "high", "/user", "안 돼요")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		assertThat(rows()).isEmpty();
	}

	@Test
	void 없는_심각도와_빈_값은_400이고_저장하지_않는다() throws Exception {
		report(tester, "blocker", "/user", "안 돼요")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		report(tester, "HIGH", "/user", "안 돼요").andExpect(status().isBadRequest());
		report(tester, null, "/user", "안 돼요").andExpect(status().isBadRequest());
		report(tester, "high", "/user", "   ")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		report(tester, "high", "/user", null).andExpect(status().isBadRequest());
		report(tester, "high", null, "안 돼요").andExpect(status().isBadRequest());
		report(tester, "{}").andExpect(status().isBadRequest());

		assertThat(rows()).isEmpty();
	}

	@Test
	void 주소가_슬래시로_시작하지_않거나_300자를_넘으면_400이다() throws Exception {
		report(tester, "high", "https://example.com/user", "안 돼요")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		report(tester, "high", "/" + "a".repeat(300), "안 돼요").andExpect(status().isBadRequest());
		report(tester, "high", "/" + "a".repeat(299), "안 돼요").andExpect(status().isCreated());

		assertThat(rows()).hasSize(1);
	}

	@Test
	void 내용은_500자까지_받고_501자는_400이다() throws Exception {
		report(tester, "medium", "/user", "가".repeat(500)).andExpect(status().isCreated());
		report(tester, "medium", "/user", "가".repeat(501))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));

		assertThat(rows()).hasSize(1);
	}

	@Test
	void NUL_문자가_있으면_500이_아니라_400이다() throws Exception {
		report(tester, "medium", "/user", "앞\u0000뒤")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		report(tester, "medium", "/us\u0000er", "안 돼요")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));

		assertThat(rows()).isEmpty();
	}

	@Test
	void 신고는_이용_기록_이벤트로_남지_않는다() throws Exception {
		report(tester, "high", "/user", "안 돼요").andExpect(status().isCreated());
		awaitEventWrites();

		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM events", Integer.class)).isZero();
	}

	@Test
	void users_행을_지우면_신고도_함께_지워진다() throws Exception {
		report(tester, "high", "/user", "안 돼요").andExpect(status().isCreated());

		jdbcTemplate.update("DELETE FROM users WHERE id = ?", tester);

		assertThat(rows()).isEmpty();
	}
}
