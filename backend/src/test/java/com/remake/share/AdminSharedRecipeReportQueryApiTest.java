package com.remake.share;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import com.remake.auth.application.port.out.JwtTokenPort;
import com.remake.global.config.AuthProperties;
import com.remake.share.application.port.in.PublishSharedRecipeUseCase;
import com.remake.share.application.port.in.ReportSharedRecipeUseCase;
import com.remake.share.application.port.in.SharedRecipePhotoUpload;
import com.remake.share.domain.SharedRecipeReportReason;
import com.remake.support.IntegrationTestSupport;
import com.remake.user.domain.UserRole;

import jakarta.servlet.http.Cookie;

class AdminSharedRecipeReportQueryApiTest extends IntegrationTestSupport {
	private static final byte[] JPEG = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, 1};
	@Autowired private PublishSharedRecipeUseCase publish;
	@Autowired private ReportSharedRecipeUseCase reports;
	@Autowired private JwtTokenPort tokens;
	@Autowired private AuthProperties auth;

	private Long post(Long author) {
		return publish.publish(author, createRecipe(author), "신고 글", new SharedRecipePhotoUpload(
				"image/jpeg", JPEG.length, () -> new ByteArrayInputStream(JPEG)));
	}

	private Long reportedBy(Long id, SharedRecipeReportReason reason) {
		reports.report(createUser(), id, reason);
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

	private void handle(Long adminId, Long id, String result) throws Exception {
		mockMvc.perform(patch("/api/v1/admin/reports/" + id).cookie(cookie(adminId, UserRole.ADMIN))
				.contentType(MediaType.APPLICATION_JSON).content("{\"result\":\"" + result + "\"}"))
				.andExpect(status().isOk());
	}

	@Test
	void 대기_목록은_신고_많은_글부터_글_단위로_묶고_메뉴_숫자를_준다() throws Exception {
		Long many = post(createUser());
		reportedBy(many, SharedRecipeReportReason.OFFENSIVE_IMAGE);
		reportedBy(many, SharedRecipeReportReason.AD_TITLE);
		Long single = reportedBy(post(createUser()), SharedRecipeReportReason.OTHER);
		Long handled = reportedBy(post(createUser()), SharedRecipeReportReason.OTHER);
		handle(admin(), handled, "NO_ISSUE");

		mockMvc.perform(get("/api/v1/admin/reports").cookie(cookie(admin(), UserRole.ADMIN)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.pendingCount").value(2))
				.andExpect(jsonPath("$.totalElements").value(2))
				.andExpect(jsonPath("$.hasNext").value(false))
				.andExpect(jsonPath("$.content[0].sharedRecipeId").value(many))
				.andExpect(jsonPath("$.content[0].reportCount").value(2))
				.andExpect(jsonPath("$.content[0].reasonCounts.length()").value(2))
				.andExpect(jsonPath("$.content[0].status").value("PENDING"))
				.andExpect(jsonPath("$.content[0].result").value(nullValue()))
				.andExpect(jsonPath("$.content[0].imageUrl").value("/api/v1/user/shared-recipe-photos/" + many))
				.andExpect(jsonPath("$.content[1].sharedRecipeId").value(single));
	}

	@Test
	void 처리완료_목록은_처리결과와_제재를_보여준다() throws Exception {
		Long author = createUser(); Long id = reportedBy(post(author), SharedRecipeReportReason.AD_TITLE);
		Long adminId = admin();
		handle(adminId, id, "VIOLATION");

		mockMvc.perform(get("/api/v1/admin/reports").param("status", "DONE")
						.cookie(cookie(adminId, UserRole.ADMIN)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.pendingCount").value(0))
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].sharedRecipeId").value(id))
				.andExpect(jsonPath("$.content[0].status").value("DONE"))
				.andExpect(jsonPath("$.content[0].result").value("VIOLATION"))
				.andExpect(jsonPath("$.content[0].imageUrl").value(nullValue()))
				.andExpect(jsonPath("$.content[0].handledBy").value(adminId))
				.andExpect(jsonPath("$.content[0].handledAt").isNotEmpty())
				.andExpect(jsonPath("$.content[0].authorViolationCount").value(1))
				.andExpect(jsonPath("$.content[0].sanction.level").value(1))
				.andExpect(jsonPath("$.content[0].sanction.type").value("SHARE_BAN"))
				.andExpect(jsonPath("$.content[0].sanction.days").value(7));
	}

	@Test
	void 목록은_페이지를_나누고_다음_페이지_여부를_준다() throws Exception {
		for (int i = 0; i < 3; i++) {
			reportedBy(post(createUser()), SharedRecipeReportReason.OTHER);
		}
		Long adminId = admin();
		mockMvc.perform(get("/api/v1/admin/reports").param("size", "2").cookie(cookie(adminId, UserRole.ADMIN)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(2))
				.andExpect(jsonPath("$.totalElements").value(3))
				.andExpect(jsonPath("$.hasNext").value(true));
		mockMvc.perform(get("/api/v1/admin/reports").param("size", "2").param("page", "1")
						.cookie(cookie(adminId, UserRole.ADMIN)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.hasNext").value(false));
	}

	@Test
	void 잘못된_상태와_크기는_400이다() throws Exception {
		Long adminId = admin();
		mockMvc.perform(get("/api/v1/admin/reports").param("status", "FOO").cookie(cookie(adminId, UserRole.ADMIN)))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		mockMvc.perform(get("/api/v1/admin/reports").param("size", "0").cookie(cookie(adminId, UserRole.ADMIN)))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
	}

	@Test
	void 상세는_신고_목록과_작성자_제재_다음_제재를_보여준다() throws Exception {
		Long author = createUser(); Long id = post(author);
		reportedBy(id, SharedRecipeReportReason.OFFENSIVE_IMAGE);
		reportedBy(id, SharedRecipeReportReason.DANGEROUS_RECIPE);

		mockMvc.perform(get("/api/v1/admin/reports/" + id).cookie(cookie(admin(), UserRole.ADMIN)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.sharedRecipe.id").value(id))
				.andExpect(jsonPath("$.sharedRecipe.title").value("신고 글"))
				.andExpect(jsonPath("$.sharedRecipe.imageUrl").value("/api/v1/user/shared-recipe-photos/" + id))
				.andExpect(jsonPath("$.sharedRecipe.saveCount").value(0))
				.andExpect(jsonPath("$.sharedRecipe.recipe.servings").value(1))
				.andExpect(jsonPath("$.sharedRecipe.recipe.time").value(10))
				.andExpect(jsonPath("$.status").value("PENDING"))
				.andExpect(jsonPath("$.reports.length()").value(2))
				.andExpect(jsonPath("$.author.userId").value(author))
				.andExpect(jsonPath("$.author.violationCount").value(0))
				.andExpect(jsonPath("$.author.currentSanction").value(nullValue()))
				.andExpect(jsonPath("$.nextSanction.level").value(1))
				.andExpect(jsonPath("$.nextSanction.type").value("SHARE_BAN"))
				.andExpect(jsonPath("$.nextSanction.days").value(7))
				.andExpect(jsonPath("$.handled").value(nullValue()));
	}

	@Test
	void 처리한_뒤_상세는_처리_결과와_현재_제재를_보여준다() throws Exception {
		Long author = createUser(); Long id = reportedBy(post(author), SharedRecipeReportReason.OTHER);
		Long adminId = admin();
		handle(adminId, id, "VIOLATION");

		mockMvc.perform(get("/api/v1/admin/reports/" + id).cookie(cookie(adminId, UserRole.ADMIN)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.sharedRecipe.imageUrl").value(nullValue()))
				.andExpect(jsonPath("$.status").value("DONE"))
				.andExpect(jsonPath("$.author.violationCount").value(1))
				.andExpect(jsonPath("$.author.currentSanction.level").value(1))
				.andExpect(jsonPath("$.author.currentSanction.type").value("SHARE_BAN"))
				.andExpect(jsonPath("$.nextSanction.level").value(2))
				.andExpect(jsonPath("$.nextSanction.days").value(30))
				.andExpect(jsonPath("$.handled.result").value("VIOLATION"))
				.andExpect(jsonPath("$.handled.handledBy").value(adminId))
				.andExpect(jsonPath("$.handled.sanction.level").value(1))
				.andExpect(jsonPath("$.handled.sanction.endsAt").isNotEmpty());
	}

	@Test
	void 네번_제재를_받은_작성자는_다음_제재가_없고_현재_제재는_영구다() throws Exception {
		Long author = createUser(); Long id = reportedBy(post(author), SharedRecipeReportReason.OTHER);
		Long adminId = admin();
		LocalDateTime now = LocalDateTime.now(clock);
		String[] rows = {
				"1|SHARE_BAN|" + "-30|" + "-23",
				"2|SHARE_BAN|" + "-20|" + "10",
				"3|ACCOUNT_BAN|" + "-10|" + "20",
				"4|ACCOUNT_BAN|" + "-5|"
		};
		for (String row : rows) {
			String[] parts = row.split("\\|", -1);
			int level = Integer.parseInt(parts[0]);
			jdbcTemplate.update("""
					INSERT INTO user_sanctions (user_id, shared_recipe_id, level, type, starts_at, ends_at, admin_id, created_at)
					VALUES (?, ?, ?, ?, ?, ?, ?, ?)
					""", author, id, level, parts[1], now.plusDays(Long.parseLong(parts[2])),
					parts[3].isEmpty() ? null : now.plusDays(Long.parseLong(parts[3])), adminId, now);
		}

		mockMvc.perform(get("/api/v1/admin/reports/" + id).cookie(cookie(adminId, UserRole.ADMIN)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.author.violationCount").value(4))
				.andExpect(jsonPath("$.author.currentSanction.level").value(4))
				.andExpect(jsonPath("$.author.currentSanction.type").value("ACCOUNT_BAN"))
				.andExpect(jsonPath("$.author.currentSanction.endsAt").value(nullValue()))
				.andExpect(jsonPath("$.nextSanction").value(nullValue()));
	}

	@Test
	void 신고가_없는_글은_404이고_일반_사용자는_403이다() throws Exception {
		Long id = post(createUser());
		Long adminId = admin();
		mockMvc.perform(get("/api/v1/admin/reports/" + id).cookie(cookie(adminId, UserRole.ADMIN)))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("REPORT_NOT_FOUND"));

		Long reported = reportedBy(id, SharedRecipeReportReason.OTHER);
		mockMvc.perform(get("/api/v1/admin/reports/" + reported).cookie(cookie(createUser(), UserRole.USER)))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}
}
