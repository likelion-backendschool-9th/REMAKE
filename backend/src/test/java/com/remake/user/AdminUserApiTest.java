package com.remake.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import com.remake.auth.application.port.out.JwtTokenPort;
import com.remake.global.config.AuthProperties;
import com.remake.share.application.port.in.PublishSharedRecipeUseCase;
import com.remake.share.application.port.in.SharedRecipePhotoUpload;
import com.remake.support.IntegrationTestSupport;
import com.remake.user.domain.UserRole;

import jakarta.servlet.http.Cookie;

class AdminUserApiTest extends IntegrationTestSupport {
	private static final byte[] JPEG = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, 1};
	@Autowired private PublishSharedRecipeUseCase publish;
	@Autowired private JwtTokenPort tokens;
	@Autowired private AuthProperties auth;

	private Long admin() {
		Long id = createUser();
		jdbcTemplate.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", id);
		return id;
	}

	private Cookie cookie(Long user, UserRole role) {
		return new Cookie(auth.accessCookieName(), tokens.issueAccessToken(user, role));
	}

	/** 실제 공유 글을 하나 만들고, 그 글을 근거로 한 제재를 넣는다. level 4만 endsAt이 null이다. */
	private void sanction(Long userId, int level, LocalDateTime startsAt, LocalDateTime endsAt) {
		Long author = createUser();
		Long post = publish.publish(author, createRecipe(author), "제재 글", new SharedRecipePhotoUpload(
				"image/jpeg", JPEG.length, () -> new ByteArrayInputStream(JPEG)));
		String type = level <= 2 ? "SHARE_BAN" : "ACCOUNT_BAN";
		jdbcTemplate.update("""
				INSERT INTO user_sanctions (user_id, shared_recipe_id, level, type, starts_at, ends_at, admin_id, created_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?)
				""", userId, post, level, type, Timestamp.valueOf(startsAt),
				endsAt == null ? null : Timestamp.valueOf(endsAt), admin(), Timestamp.valueOf(startsAt));
		if ("ACCOUNT_BAN".equals(type)) {
			evictAccountBanCache(userId);
		}
	}

	/** 관리자 조정이 아닌 주간 보상 행을 직접 넣는다. 주·순위는 테스트마다 다른 주를 써서 유일 제약과 겹치지 않게 한다. */
	private void weeklyGrant(Long userId, LocalDate weekStart, int amount, int remaining, LocalDateTime expiresAt) {
		jdbcTemplate.update("""
				INSERT INTO generation_quota_grants (user_id, week_start, rank_no, amount, remaining, expires_at, created_at)
				VALUES (?, ?, 1, ?, ?, ?, ?)
				""", userId, Date.valueOf(weekStart), amount, remaining, Timestamp.valueOf(expiresAt),
				Timestamp.valueOf(LocalDateTime.now(clock).minusDays(1)));
	}

	private int remainingOf(Long grantId) {
		return jdbcTemplate.queryForObject("SELECT remaining FROM generation_quota_grants WHERE id = ?", Integer.class,
				grantId);
	}

	private void adjust(Long adminId, Long userId, String body) throws Exception {
		mockMvc.perform(post("/api/v1/admin/users/" + userId + "/generation-quota-adjustments")
				.cookie(cookie(adminId, UserRole.ADMIN)).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isCreated());
	}

	@Test
	void 운영자가_아니면_사용자_관리를_쓸_수_없다() throws Exception {
		Long user = createUser();
		mockMvc.perform(get("/api/v1/admin/users").cookie(cookie(user, UserRole.USER)))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/v1/admin/users/" + user).cookie(cookie(user, UserRole.USER)))
				.andExpect(status().isForbidden());
		mockMvc.perform(post("/api/v1/admin/users/" + user + "/generation-quota-adjustments")
						.cookie(cookie(user, UserRole.USER)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"delta\":1,\"reason\":\"보상\"}"))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/v1/admin/users")).andExpect(status().isUnauthorized());
	}

	@Test
	void 목록은_이메일_없이_회원_번호와_제재를_보여준다() throws Exception {
		Long user = createUser();
		mockMvc.perform(get("/api/v1/admin/users").param("userId", String.valueOf(user))
						.cookie(cookie(admin(), UserRole.ADMIN)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].userId").value(user))
				.andExpect(jsonPath("$.content[0].provider").value("KAKAO"))
				.andExpect(jsonPath("$.content[0].plan").value("BASIC"))
				.andExpect(jsonPath("$.content[0].violationCount").value(0))
				.andExpect(jsonPath("$.content[0].sanction").doesNotExist())
				.andExpect(jsonPath("$.content[0].email").doesNotExist());
	}

	@Test
	void 제재_필터는_지금_유효한_제재가_있는_회원만_거른다() throws Exception {
		LocalDateTime now = LocalDateTime.now(clock);
		Long active = createUser();
		Long expired = createUser();
		Long none = createUser();
		sanction(active, 3, now.minusHours(1), now.plusDays(30));
		sanction(expired, 1, now.minusDays(40), now.minusDays(10));

		mockMvc.perform(get("/api/v1/admin/users").param("filter", "SANCTIONED")
						.param("userId", String.valueOf(active)).cookie(cookie(admin(), UserRole.ADMIN)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].sanction.type").value("ACCOUNT_BAN"));
		mockMvc.perform(get("/api/v1/admin/users").param("filter", "SANCTIONED")
						.param("userId", String.valueOf(expired)).cookie(cookie(admin(), UserRole.ADMIN)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(0));
		mockMvc.perform(get("/api/v1/admin/users").param("userId", String.valueOf(none))
						.cookie(cookie(admin(), UserRole.ADMIN)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1));
	}

	@Test
	void 잘못된_필터와_없는_회원_검색은_목록을_깨뜨리지_않는다() throws Exception {
		mockMvc.perform(get("/api/v1/admin/users").param("filter", "FOO").cookie(cookie(admin(), UserRole.ADMIN)))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		mockMvc.perform(get("/api/v1/admin/users").param("userId", "999999999")
						.cookie(cookie(admin(), UserRole.ADMIN)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(0));
	}

	@Test
	void 상세는_횟수_잔여와_계정_정지_여부와_제재_이력을_보여준다() throws Exception {
		LocalDateTime now = LocalDateTime.now(clock);
		Long user = createUser();
		sanction(user, 1, now.minusDays(40), now.minusDays(33));
		sanction(user, 3, now.minusHours(1), now.plusDays(30));
		weeklyGrant(user, LocalDate.of(2030, 1, 7), 10, 4, now.plusDays(10));

		mockMvc.perform(get("/api/v1/admin/users/" + user).cookie(cookie(admin(), UserRole.ADMIN)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.userId").value(user))
				.andExpect(jsonPath("$.email").doesNotExist())
				.andExpect(jsonPath("$.quota.rewardRemaining").value(4))
				.andExpect(jsonPath("$.quota.blocked").value(true))
				.andExpect(jsonPath("$.currentSanction.level").value(3))
				.andExpect(jsonPath("$.currentSanction.type").value("ACCOUNT_BAN"))
				.andExpect(jsonPath("$.sanctions.length()").value(2))
				.andExpect(jsonPath("$.sanctions[0].level").value(1))
				.andExpect(jsonPath("$.sanctions[0].sharedRecipeTitle").value("제재 글"));
	}

	@Test
	void 공유글_정지만_있으면_계정_정지가_아니다() throws Exception {
		LocalDateTime now = LocalDateTime.now(clock);
		Long user = createUser();
		sanction(user, 2, now.minusHours(1), now.plusDays(30));

		mockMvc.perform(get("/api/v1/admin/users/" + user).cookie(cookie(admin(), UserRole.ADMIN)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.quota.blocked").value(false))
				.andExpect(jsonPath("$.currentSanction.type").value("SHARE_BAN"));
	}

	@Test
	void 없는_회원_상세는_404다() throws Exception {
		mockMvc.perform(get("/api/v1/admin/users/999999999").cookie(cookie(admin(), UserRole.ADMIN)))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
	}

	@Test
	void 회원_번호가_0이하이면_400이다() throws Exception {
		mockMvc.perform(get("/api/v1/admin/users/0").cookie(cookie(admin(), UserRole.ADMIN)))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		mockMvc.perform(get("/api/v1/admin/users").param("userId", "-1").cookie(cookie(admin(), UserRole.ADMIN)))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
	}

	@Test
	void 횟수를_늘리면_보상_잔여가_늘고_조정_행이_남는다() throws Exception {
		Long adminId = admin();
		Long user = createUser();
		mockMvc.perform(post("/api/v1/admin/users/" + user + "/generation-quota-adjustments")
						.cookie(cookie(adminId, UserRole.ADMIN)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"delta\":3,\"reason\"  :  \"  이벤트 보상  \"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.rewardRemaining").value(3));

		Integer rows = jdbcTemplate.queryForObject("""
				SELECT count(*) FROM generation_quota_grants
				WHERE user_id = ? AND grant_type = 'ADMIN_ADJUST' AND amount = 3 AND remaining = 3
				  AND admin_id = ? AND reason = '이벤트 보상' AND week_start IS NULL AND rank_no IS NULL
				""", Integer.class, user, adminId);
		assertThat(rows).isEqualTo(1);
	}

	@Test
	void 횟수를_줄이면_만료가_가까운_보상부터_깎는다() throws Exception {
		LocalDateTime now = LocalDateTime.now(clock);
		Long adminId = admin();
		Long user = createUser();
		weeklyGrant(user, LocalDate.of(2030, 1, 14), 10, 10, now.plusDays(10));
		Long grantId = jdbcTemplate.queryForObject(
				"SELECT id FROM generation_quota_grants WHERE user_id = ?", Long.class, user);
		adjust(adminId, user, "{\"delta\":5,\"reason\":\"보정\"}");

		mockMvc.perform(post("/api/v1/admin/users/" + user + "/generation-quota-adjustments")
						.cookie(cookie(adminId, UserRole.ADMIN)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"delta\":-12,\"reason\":\"중복 지급 회수\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.rewardRemaining").value(3));

		assertThat(remainingOf(grantId)).isZero();
	}

	@Test
	void 보상_잔여보다_많이_줄이면_400이다() throws Exception {
		Long adminId = admin();
		Long user = createUser();
		adjust(adminId, user, "{\"delta\":2,\"reason\":\"보정\"}");

		mockMvc.perform(post("/api/v1/admin/users/" + user + "/generation-quota-adjustments")
						.cookie(cookie(adminId, UserRole.ADMIN)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"delta\":-3,\"reason\":\"회수\"}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		mockMvc.perform(post("/api/v1/admin/users/" + user + "/generation-quota-adjustments")
						.cookie(cookie(adminId, UserRole.ADMIN)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"delta\":0,\"reason\":\"회수\"}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
	}

	@Test
	void 계정_정지_또는_탈퇴_회원은_조정할_수_없다() throws Exception {
		Long adminId = admin();
		Long banned = createUser();
		sanction(banned, 3, LocalDateTime.now(clock).minusDays(1), LocalDateTime.now(clock).plusDays(29));
		mockMvc.perform(post("/api/v1/admin/users/" + banned + "/generation-quota-adjustments")
						.cookie(cookie(adminId, UserRole.ADMIN)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"delta\":1,\"reason\":\"보상\"}"))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("QUOTA_ADJUST_NOT_ALLOWED"));

		Long withdrawn = createUser();
		jdbcTemplate.update("UPDATE users SET deleted_at = ? WHERE id = ?",
				Timestamp.valueOf(LocalDateTime.now(clock)), withdrawn);
		mockMvc.perform(post("/api/v1/admin/users/" + withdrawn + "/generation-quota-adjustments")
						.cookie(cookie(adminId, UserRole.ADMIN)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"delta\":1,\"reason\":\"보상\"}"))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("QUOTA_ADJUST_NOT_ALLOWED"));
	}

	@Test
	void 사유가_없거나_비어_있으면_400이다() throws Exception {
		Long adminId = admin();
		Long user = createUser();
		mockMvc.perform(post("/api/v1/admin/users/" + user + "/generation-quota-adjustments")
						.cookie(cookie(adminId, UserRole.ADMIN)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"delta\":1}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ADMIN_REASON_REQUIRED"));
		mockMvc.perform(post("/api/v1/admin/users/" + user + "/generation-quota-adjustments")
						.cookie(cookie(adminId, UserRole.ADMIN)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"delta\":1,\"reason\":\"   \"}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ADMIN_REASON_REQUIRED"));
	}

	@Test
	void 조정_횟수는_한_번에_100까지만_받고_범위_밖은_400이다() throws Exception {
		Long adminId = admin();
		Long user = createUser();
		// 범위 밖: 101·-101, int 최솟값(부호 반전해도 음수로 남는 값), int 최댓값
		for (String delta : new String[] {"101", "-101", "-2147483648", "2147483647"}) {
			mockMvc.perform(post("/api/v1/admin/users/" + user + "/generation-quota-adjustments")
							.cookie(cookie(adminId, UserRole.ADMIN)).contentType(MediaType.APPLICATION_JSON)
							.content("{\"delta\":" + delta + ",\"reason\":\"보상\"}"))
					.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		}
		// 경계값 100은 통과하고 보상 잔여가 100이 된다
		mockMvc.perform(post("/api/v1/admin/users/" + user + "/generation-quota-adjustments")
						.cookie(cookie(adminId, UserRole.ADMIN)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"delta\":100,\"reason\":\"보상\"}"))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.rewardRemaining").value(100));
	}

	@Test
	void 없는_회원은_조정할_수_없고_델타가_없으면_400이다() throws Exception {
		Long adminId = admin();
		mockMvc.perform(post("/api/v1/admin/users/999999999/generation-quota-adjustments")
						.cookie(cookie(adminId, UserRole.ADMIN)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"delta\":1,\"reason\":\"보상\"}"))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
		// int4 advisory lock 키 범위를 넘는 id도 ArithmeticException(500)이 아니라 USER_NOT_FOUND다.
		mockMvc.perform(post("/api/v1/admin/users/3000000000/generation-quota-adjustments")
						.cookie(cookie(adminId, UserRole.ADMIN)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"delta\":1,\"reason\":\"보상\"}"))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
		Long user = createUser();
		mockMvc.perform(post("/api/v1/admin/users/" + user + "/generation-quota-adjustments")
						.cookie(cookie(adminId, UserRole.ADMIN)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"reason\":\"보상\"}"))
				.andExpect(status().isBadRequest());
	}
}
