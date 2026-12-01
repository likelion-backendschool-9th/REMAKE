package com.remake.share;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.remake.auth.application.port.out.JwtTokenPort;
import com.remake.global.config.AuthProperties;
import com.remake.share.application.port.in.PublishSharedRecipeUseCase;
import com.remake.share.application.port.in.ReportSharedRecipeUseCase;
import com.remake.share.application.port.in.SharedRecipePhotoUpload;
import com.remake.share.domain.SharedRecipeReportReason;
import com.remake.support.IntegrationTestSupport;
import com.remake.user.domain.UserRole;

import jakarta.servlet.http.Cookie;

class AdminSharedRecipeReportApiTest extends IntegrationTestSupport {
	private static final byte[] JPEG = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, 1};
	@Autowired private PublishSharedRecipeUseCase publish;
	@Autowired private ReportSharedRecipeUseCase reports;
	@Autowired private JwtTokenPort tokens;
	@Autowired private AuthProperties auth;

	private Long post(Long author) {
		return publish.publish(author, createRecipe(author), "신고 대상", new SharedRecipePhotoUpload(
				"image/jpeg", JPEG.length, () -> new ByteArrayInputStream(JPEG)));
	}

	private Long reported(Long author) {
		Long id = post(author);
		reports.report(createUser(), id, SharedRecipeReportReason.OTHER);
		return id;
	}

	private Long admin() {
		Long id = createUser();
		jdbcTemplate.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", id);
		return id;
	}

	private Cookie cookie(Long user, UserRole role) {
		return new Cookie(auth.accessCookieName(), tokens.issueAccessToken(user, role));
	}

	private MockHttpServletRequestBuilder handle(Long adminId, Long id, String body) {
		return patch("/api/v1/admin/reports/" + id).cookie(cookie(adminId, UserRole.ADMIN))
				.contentType(MediaType.APPLICATION_JSON).content(body);
	}

	private String postStatus(Long id) {
		return jdbcTemplate.queryForObject("SELECT status FROM shared_recipes WHERE id = ?", String.class, id);
	}

	private long sanctionCount() {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM user_sanctions", Long.class);
	}

	@Test
	void 위반은_글을_숨기고_신고를_처리하고_1차_공유정지_7일을_건다() throws Exception {
		Long author = createUser(); Long id = reported(author);
		Long reporter = createUser(); reports.report(reporter, id, SharedRecipeReportReason.AD_TITLE);
		Long adminId = admin();
		LocalDateTime now = LocalDateTime.now(clock);

		mockMvc.perform(handle(adminId, id, "{\"result\":\"VIOLATION\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.result").value("VIOLATION"))
				.andExpect(jsonPath("$.sanction.level").value(1))
				.andExpect(jsonPath("$.sanction.type").value("SHARE_BAN"));

		assertThat(postStatus(id)).isEqualTo("HIDDEN");
		assertThat(jdbcTemplate.queryForList("SELECT status, result, handled_by, handled_at FROM shared_recipe_reports WHERE shared_recipe_id = ?", id))
				.hasSize(2)
				.allSatisfy(row -> {
					assertThat(row.get("status")).isEqualTo("DONE");
					assertThat(row.get("result")).isEqualTo("VIOLATION");
					assertThat(row.get("handled_by")).isEqualTo(adminId);
					assertThat(row.get("handled_at")).isNotNull();
				});
		Map<String, Object> sanction = jdbcTemplate.queryForMap("SELECT * FROM user_sanctions");
		assertThat(sanction.get("user_id")).isEqualTo(author);
		assertThat(sanction.get("shared_recipe_id")).isEqualTo(id);
		assertThat(sanction.get("level")).isEqualTo(1);
		assertThat(sanction.get("type")).isEqualTo("SHARE_BAN");
		assertThat(sanction.get("starts_at")).isEqualTo(Timestamp.valueOf(now));
		assertThat(sanction.get("ends_at")).isEqualTo(Timestamp.valueOf(now.plusDays(7)));
		assertThat(sanction.get("admin_id")).isEqualTo(adminId);
	}

	@Test
	void 문제없음은_글과_제재를_그대로_두고_대기_신고만_처리한다() throws Exception {
		Long id = reported(createUser());
		mockMvc.perform(handle(admin(), id, "{\"result\":\"NO_ISSUE\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.result").value("NO_ISSUE"))
				.andExpect(jsonPath("$.sanction").value(nullValue()));

		assertThat(postStatus(id)).isEqualTo("VISIBLE");
		assertThat(sanctionCount()).isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT result FROM shared_recipe_reports WHERE shared_recipe_id = ?", String.class, id))
				.isEqualTo("NO_ISSUE");
	}

	@Test
	void 삭제는_글의_제목과_사진을_지우고_1차_공유정지를_건다() throws Exception {
		Long author = createUser(); Long id = reported(author);
		mockMvc.perform(handle(admin(), id, "{\"result\":\"DELETED\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.result").value("DELETED"))
				.andExpect(jsonPath("$.sanction.level").value(1))
				.andExpect(jsonPath("$.sanction.type").value("SHARE_BAN"));

		assertThat(jdbcTemplate.queryForMap("SELECT status, title, image_key FROM shared_recipes WHERE id = ?", id))
				.containsEntry("status", "DELETED").containsEntry("title", null).containsEntry("image_key", null);
		assertThat(jdbcTemplate.queryForObject("SELECT user_id FROM user_sanctions", Long.class)).isEqualTo(author);
	}

	@Test
	void 같은_글을_두_번_처리하면_409이고_제재는_늘지_않는다() throws Exception {
		Long id = reported(createUser()); Long adminId = admin();
		mockMvc.perform(handle(adminId, id, "{\"result\":\"VIOLATION\"}")).andExpect(status().isOk());

		mockMvc.perform(handle(adminId, id, "{\"result\":\"NO_ISSUE\"}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("REPORT_ALREADY_HANDLED"));
		assertThat(sanctionCount()).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT result FROM shared_recipe_reports WHERE shared_recipe_id = ?", String.class, id))
				.isEqualTo("VIOLATION");
	}

	@Test
	void 신고가_없는_글과_없는_글은_404_REPORT_NOT_FOUND다() throws Exception {
		Long id = post(createUser()); Long adminId = admin();
		for (Long target : new Long[]{id, 999999L}) {
			mockMvc.perform(handle(adminId, target, "{\"result\":\"VIOLATION\"}"))
					.andExpect(status().isNotFound())
					.andExpect(jsonPath("$.code").value("REPORT_NOT_FOUND"));
		}
		assertThat(postStatus(id)).isEqualTo("VISIBLE");
		assertThat(sanctionCount()).isZero();
	}

	@Test
	void 위반이_네번이면_1차부터_4차까지_단계와_기간이_맞고_5차는_글만_숨긴다() throws Exception {
		Long author = createUser(); Long adminId = admin();
		// 1차 공유 정지가 걸리면 같은 회원은 글을 올릴 수 없으므로(#231) 다섯 글을 제재 전에 모두 올려 두고 처리만 순서대로 한다.
		Long[] posts = new Long[5];
		for (int i = 0; i < posts.length; i++) {
			posts[i] = reported(author);
		}
		String[][] expected = {{"1", "SHARE_BAN", "7"}, {"2", "SHARE_BAN", "30"},
				{"3", "ACCOUNT_BAN", "30"}, {"4", "ACCOUNT_BAN", null}};
		for (int i = 0; i < expected.length; i++) {
			String[] step = expected[i];
			Long id = posts[i];
			mockMvc.perform(handle(adminId, id, "{\"result\":\"VIOLATION\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.sanction.level").value(Integer.parseInt(step[0])))
					.andExpect(jsonPath("$.sanction.type").value(step[1]));
		}
		assertThat(jdbcTemplate.queryForList("""
				SELECT level || ':' || type || ':' || COALESCE((ends_at::date - starts_at::date)::text, 'permanent')
				FROM user_sanctions ORDER BY level
				""", String.class))
				.containsExactly("1:SHARE_BAN:7", "2:SHARE_BAN:30", "3:ACCOUNT_BAN:30", "4:ACCOUNT_BAN:permanent");
		Long fifth = posts[4];
		mockMvc.perform(handle(adminId, fifth, "{\"result\":\"VIOLATION\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.result").value("VIOLATION"))
				.andExpect(jsonPath("$.sanction").value(nullValue()));
		assertThat(postStatus(fifth)).isEqualTo("HIDDEN");
		assertThat(sanctionCount()).isEqualTo(4);
	}

	@Test
	void 관리자가_아니면_403이고_로그인이_없으면_401이다() throws Exception {
		Long id = reported(createUser());
		mockMvc.perform(patch("/api/v1/admin/reports/" + id).cookie(cookie(createUser(), UserRole.USER))
						.contentType(MediaType.APPLICATION_JSON).content("{\"result\":\"VIOLATION\"}"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(patch("/api/v1/admin/reports/" + id).contentType(MediaType.APPLICATION_JSON)
						.content("{\"result\":\"VIOLATION\"}"))
				.andExpect(status().isUnauthorized());
		assertThat(postStatus(id)).isEqualTo("VISIBLE");
		assertThat(sanctionCount()).isZero();
	}

	@Test
	void 결과가_없거나_정의에_없으면_400이다() throws Exception {
		Long id = reported(createUser()); Long adminId = admin();
		for (String body : List.of("{}", "{\"result\":null}", "{\"result\":\"PHOTO\"}",
				"{\"result\":\"violation\"}")) {
			mockMvc.perform(handle(adminId, id, body)).andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		}
		assertThat(postStatus(id)).isEqualTo("VISIBLE");
	}

	@Test
	void 두_운영자가_동시에_처리해도_한쪽만_성공하고_제재는_한번만_생긴다() throws Exception {
		Long id = reported(createUser()); Long first = admin(); Long second = admin();
		CountDownLatch start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			Callable<Integer> action = () -> {
				start.await();
				return mockMvc.perform(handle(first, id, "{\"result\":\"VIOLATION\"}")).andReturn()
						.getResponse().getStatus();
			};
			Callable<Integer> other = () -> {
				start.await();
				return mockMvc.perform(handle(second, id, "{\"result\":\"DELETED\"}")).andReturn()
						.getResponse().getStatus();
			};
			var a = executor.submit(action); var b = executor.submit(other); start.countDown();
			assertThat(List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS)))
					.containsExactlyInAnyOrder(200, 409);
		}
		assertThat(sanctionCount()).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shared_recipe_reports WHERE shared_recipe_id = ? AND status = 'PENDING'", Long.class, id))
				.isZero();
	}
}
