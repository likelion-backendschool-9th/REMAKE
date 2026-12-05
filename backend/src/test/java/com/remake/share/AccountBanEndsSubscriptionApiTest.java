package com.remake.share;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.remake.auth.application.port.out.JwtTokenPort;
import com.remake.global.config.AuthProperties;
import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.share.application.port.in.PublishSharedRecipeUseCase;
import com.remake.share.application.port.in.ReportSharedRecipeUseCase;
import com.remake.share.application.port.in.SharedRecipePhotoUpload;
import com.remake.share.domain.SharedRecipeReportReason;
import com.remake.subscription.application.port.out.TossBillingPort;
import com.remake.support.IntegrationTestSupport;
import com.remake.user.domain.UserRole;

import jakarta.servlet.http.Cookie;

/**
 * #547: ACCOUNT_BAN 적용 시 미종료 구독을 즉시 종료한다.
 * 결제 후 7일·혜택 미사용이면 전액 환불(E89)하고, 아니면 E88 {@code account_banned}로 끝낸다.
 */
class AccountBanEndsSubscriptionApiTest extends IntegrationTestSupport {
	private static final byte[] JPEG = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, 1};

	@Autowired private PublishSharedRecipeUseCase publish;
	@Autowired private ReportSharedRecipeUseCase reports;
	@Autowired private JwtTokenPort tokens;
	@Autowired private AuthProperties auth;

	@Test
	void 삼차_계정_정지_시_7일_미사용이면_전액_환불하고_구독이_종료된다() throws Exception {
		Long author = createUser();
		startSubscription(author, "auth-ban-3", "cust-ban-3");
		seedSanctions(author, 2);
		Long postId = reported(author);

		mockMvc.perform(handle(admin(), postId, "{\"result\":\"VIOLATION\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.sanction.type").value("ACCOUNT_BAN"))
				.andExpect(jsonPath("$.sanction.level").value(3));

		assertSubscriptionRefunded(author, "pay-cust-ban-3");
	}

	@Test
	void 영구_계정_정지_시_7일_미사용이면_전액_환불하고_구독이_종료된다() throws Exception {
		Long author = createUser();
		startSubscription(author, "auth-ban-4", "cust-ban-4");
		seedSanctions(author, 3);
		Long postId = reported(author);

		mockMvc.perform(handle(admin(), postId, "{\"result\":\"VIOLATION\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.sanction.type").value("ACCOUNT_BAN"))
				.andExpect(jsonPath("$.sanction.level").value(4));

		assertSubscriptionRefunded(author, "pay-cust-ban-4");
	}

	@Test
	void 계정_정지_시_환불_기간이_지나면_account_banned로_종료한다() throws Exception {
		Long author = createUser();
		startSubscription(author, "auth-ban-late", "cust-ban-late");
		clock.advance(Duration.ofDays(7));
		seedSanctions(author, 2);
		Long postId = reported(author);

		mockMvc.perform(handle(admin(), postId, "{\"result\":\"VIOLATION\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.sanction.type").value("ACCOUNT_BAN"));

		assertSubscriptionEndedBanned(author);
		verify(tossPaymentsAdapter, never()).cancelPayment(anyString(), anyString(), anyLong());
	}

	@Test
	void 공유_정지만으로는_구독이_끝나지_않는다() throws Exception {
		Long author = createUser();
		startSubscription(author, "auth-share-ban", "cust-share-ban");
		Long postId = reported(author);

		mockMvc.perform(handle(admin(), postId, "{\"result\":\"VIOLATION\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.sanction.type").value("SHARE_BAN"));

		assertThat(jdbcTemplate.queryForObject("SELECT status FROM subscriptions WHERE user_id = ?", String.class,
				author)).isEqualTo("ACTIVE");
		assertThat(jdbcTemplate.queryForObject("SELECT plan FROM users WHERE id = ?", String.class, author))
				.isEqualTo("PREMIUM");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'subscription_ended' AND user_id = ?", Integer.class,
				author)).isZero();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'subscription_refunded' AND user_id = ?", Integer.class,
				author)).isZero();
		verify(tossPaymentsAdapter, never()).cancelPayment(anyString(), anyString(), anyLong());
	}

	@Test
	void 계정_정지_기간이_끝나면_다시_구독할_수_있다() throws Exception {
		Long author = createUser();
		startSubscription(author, "auth-ban-resub-1", "cust-ban-resub-1");
		seedSanctions(author, 2);
		Long postId = reported(author);

		mockMvc.perform(handle(admin(), postId, "{\"result\":\"VIOLATION\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.sanction.type").value("ACCOUNT_BAN"));
		assertSubscriptionRefunded(author, "pay-cust-ban-resub-1");

		clock.advance(Duration.ofDays(30).plusMinutes(1));
		evictAccountBanCache(author);
		startSubscription(author, "auth-ban-resub-2", "cust-ban-resub-2");

		assertThat(jdbcTemplate.queryForObject(
				"SELECT status FROM subscriptions WHERE user_id = ? ORDER BY id DESC LIMIT 1", String.class, author))
				.isEqualTo("ACTIVE");
		assertThat(jdbcTemplate.queryForObject("SELECT plan FROM users WHERE id = ?", String.class, author))
				.isEqualTo("PREMIUM");
	}

	private void assertSubscriptionRefunded(Long userId, String paymentKey) {
		awaitEventWrites();
		var row = jdbcTemplate.queryForMap(
				"SELECT status, billing_key FROM subscriptions WHERE user_id = ? ORDER BY id DESC LIMIT 1", userId);
		assertThat(row.get("status")).isEqualTo("ENDED");
		assertThat(row.get("billing_key")).isNull();
		assertThat(jdbcTemplate.queryForObject("SELECT plan FROM users WHERE id = ?", String.class, userId))
				.isEqualTo("BASIC");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'subscription_ended' AND user_id = ?", Integer.class,
				userId)).isZero();
		String props = jdbcTemplate.queryForObject(
				"SELECT properties::text FROM events WHERE event_name = 'subscription_refunded' AND user_id = ? ORDER BY id DESC LIMIT 1",
				String.class, userId);
		assertThat(props).contains("\"payment_amount\": 9900").contains("\"refund_amount\": 9900");
		verify(tossPaymentsAdapter).cancelPayment(eq(paymentKey), anyString(), eq(9900L));
	}

	private void assertSubscriptionEndedBanned(Long userId) {
		awaitEventWrites();
		var row = jdbcTemplate.queryForMap(
				"SELECT status, billing_key FROM subscriptions WHERE user_id = ? ORDER BY id DESC LIMIT 1", userId);
		assertThat(row.get("status")).isEqualTo("ENDED");
		assertThat(row.get("billing_key")).isNull();
		assertThat(jdbcTemplate.queryForObject("SELECT plan FROM users WHERE id = ?", String.class, userId))
				.isEqualTo("BASIC");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'subscription_refunded' AND user_id = ?", Integer.class,
				userId)).isZero();
		String props = jdbcTemplate.queryForObject(
				"SELECT properties::text FROM events WHERE event_name = 'subscription_ended' AND user_id = ? ORDER BY id DESC LIMIT 1",
				String.class, userId);
		assertThat(props).contains("\"end_reason\": \"account_banned\"");
	}

	/** 다음 위반이 level+1이 되도록 이미 끝난 제재 행을 level개 넣는다. */
	private void seedSanctions(Long userId, int levels) {
		Long evidenceOwner = createUser();
		Long evidence = publish.publish(evidenceOwner, createRecipe(evidenceOwner), "근거",
				new SharedRecipePhotoUpload("image/jpeg", JPEG.length, () -> new ByteArrayInputStream(JPEG)));
		LocalDateTime now = LocalDateTime.now(clock);
		Long adminId = createUser();
		for (int level = 1; level <= levels; level++) {
			String type = level <= 2 ? "SHARE_BAN" : "ACCOUNT_BAN";
			jdbcTemplate.update("""
					INSERT INTO user_sanctions (user_id, shared_recipe_id, level, type, starts_at, ends_at, admin_id, created_at)
					VALUES (?, ?, ?, ?, ?, ?, ?, ?)
					""", userId, evidence, level, type, Timestamp.valueOf(now.minusDays(60)),
					Timestamp.valueOf(now.minusDays(1)), adminId, Timestamp.valueOf(now.minusDays(60)));
		}
	}

	private Long reported(Long author) {
		Long id = publish.publish(author, createRecipe(author), "신고 대상",
				new SharedRecipePhotoUpload("image/jpeg", JPEG.length, () -> new ByteArrayInputStream(JPEG)));
		reports.report(createUser(), id, SharedRecipeReportReason.OTHER);
		return id;
	}

	private Long admin() {
		Long id = createUser();
		jdbcTemplate.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", id);
		return id;
	}

	private MockHttpServletRequestBuilder handle(Long adminId, Long id, String body) {
		return patch("/api/v1/admin/reports/" + id)
				.cookie(new Cookie(auth.accessCookieName(), tokens.issueAccessToken(adminId, UserRole.ADMIN)))
				.contentType(MediaType.APPLICATION_JSON).content(body);
	}

	private void startSubscription(Long userId, String authKey, String customerKey) throws Exception {
		when(tossPaymentsAdapter.issueBillingKey(eq(authKey), eq(customerKey)))
				.thenReturn(new TossBillingPort.IssuedBillingKey("billing-" + customerKey));
		when(tossPaymentsAdapter.charge(eq("billing-" + customerKey), eq(customerKey), anyString(), anyString(),
				eq(9900L))).thenReturn(new TossBillingPort.ChargedPayment("pay-" + customerKey, 9900L));

		mockMvc.perform(post("/api/v1/user/subscription")
						.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "authKey": "%s", "customerKey": "%s" }
								""".formatted(authKey, customerKey)))
				.andExpect(status().isCreated());
	}
}
