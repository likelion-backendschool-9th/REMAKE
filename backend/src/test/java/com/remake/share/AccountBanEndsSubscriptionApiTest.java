package com.remake.share;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.remake.auth.application.port.out.JwtTokenPort;
import com.remake.global.config.AuthProperties;
import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.share.application.port.in.PublishSharedRecipeUseCase;
import com.remake.share.application.port.in.ReportSharedRecipeUseCase;
import com.remake.share.application.port.in.SharedRecipePhotoUpload;
import com.remake.share.domain.SharedRecipeReportReason;
import com.remake.subscription.application.port.in.EndSubscriptionForAccountBanUseCase;
import com.remake.subscription.application.port.in.RunAccountBanRefundsUseCase;
import com.remake.subscription.application.port.out.AccountBanRefundPort;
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
	@Autowired private RunAccountBanRefundsUseCase refunds;
	@Autowired private EndSubscriptionForAccountBanUseCase endSubscription;
	@Autowired private AccountBanRefundPort refundQueue;
	@Autowired private PlatformTransactionManager transactionManager;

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

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM account_ban_refunds WHERE user_id = ?",
				Integer.class, author)).isEqualTo(1);
		verify(tossPaymentsAdapter, never()).cancelPayment(anyString(), anyString(), anyLong(), anyString());
		refunds.runDueRefunds();
		refunds.runDueRefunds();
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

		refunds.runDueRefunds();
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
		refunds.runDueRefunds();
		verify(tossPaymentsAdapter, never()).cancelPayment(anyString(), anyString(), anyLong(), anyString());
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
		refunds.runDueRefunds();
		verify(tossPaymentsAdapter, never()).cancelPayment(anyString(), anyString(), anyLong(), anyString());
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
		refunds.runDueRefunds();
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

	@Test
	void 구독_종료가_롤백되면_환불_대상도_저장하지_않는다() throws Exception {
		Long author = createUser();
		startSubscription(author, "auth-ban-rollback", "cust-ban-rollback");

		new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
			endSubscription.endForAccountBan(author);
			status.setRollbackOnly();
		});

		assertThat(jdbcTemplate.queryForObject("SELECT status FROM subscriptions WHERE user_id = ?", String.class,
				author)).isEqualTo("ACTIVE");
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM account_ban_refunds WHERE user_id = ?",
				Integer.class, author)).isZero();
	}

	@Test
	void 환불_선점_뒤_중단되어도_기간이_지나면_다른_작업자가_처리한다() throws Exception {
		Long author = createUser();
		startSubscription(author, "auth-ban-claim", "cust-ban-claim");
		endSubscription.endForAccountBan(author);
		LocalDateTime now = LocalDateTime.now(clock);
		assertThat(refundQueue.claimNext(now, now.plusMinutes(2), UUID.randomUUID())).isPresent();

		refunds.runDueRefunds();
		verify(tossPaymentsAdapter, never()).cancelPayment(anyString(), anyString(), anyLong(), anyString());
		clock.advance(Duration.ofMinutes(2));
		refunds.runDueRefunds();
		assertSubscriptionRefunded(author, "pay-cust-ban-claim");
	}

	@Test
	void 토스가_취소하고_응답이_유실되면_조회로_확정하고_취소를_다시_호출하지_않는다() throws Exception {
		Long author = createUser();
		startSubscription(author, "auth-ban-timeout", "cust-ban-timeout");
		String orderId = orderId(author);
		when(tossPaymentsAdapter.findPaymentKeyForFullCancellation(orderId, 9900L))
				.thenReturn(Optional.of("pay-cust-ban-timeout"))
				.thenReturn(Optional.empty());
		doThrow(new IllegalStateException("timeout")).when(tossPaymentsAdapter)
				.cancelPayment(eq("pay-cust-ban-timeout"), anyString(), eq(9900L), eq("account-ban-refund-" + orderId));

		endSubscription.endForAccountBan(author);
		refunds.runDueRefunds();
		clock.advance(Duration.ofMinutes(5));
		refunds.runDueRefunds();
		refunds.runDueRefunds();
		assertSubscriptionRefunded(author, "pay-cust-ban-timeout");
	}

	@Test
	void 토스에서_아직_취소되지_않았으면_같은_멱등키로_재시도한다() throws Exception {
		Long author = createUser();
		startSubscription(author, "auth-ban-retry", "cust-ban-retry");
		String orderId = orderId(author);
		doThrow(new IllegalStateException("timeout")).doNothing().when(tossPaymentsAdapter)
				.cancelPayment(eq("pay-cust-ban-retry"), anyString(), eq(9900L), eq("account-ban-refund-" + orderId));

		endSubscription.endForAccountBan(author);
		refunds.runDueRefunds();
		clock.advance(Duration.ofMinutes(5));
		refunds.runDueRefunds();
		refunds.runDueRefunds();
		awaitEventWrites();

		verify(tossPaymentsAdapter, times(2)).cancelPayment(eq("pay-cust-ban-retry"), anyString(), eq(9900L),
				eq("account-ban-refund-" + orderId));
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM account_ban_refunds WHERE order_id = ?",
				Integer.class, orderId)).isZero();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'subscription_refunded' AND user_id = ?", Integer.class,
				author)).isEqualTo(1);
	}

	@Test
	void 자동_취소_기간이_지나면_대사_대상으로_보관하고_환불_확인_뒤에만_이벤트를_남긴다() throws Exception {
		Long author = createUser();
		startSubscription(author, "auth-ban-manual", "cust-ban-manual");
		String orderId = orderId(author);
		endSubscription.endForAccountBan(author);
		clock.advance(Duration.ofDays(14));
		refunds.runDueRefunds();

		verify(tossPaymentsAdapter, never()).cancelPayment(anyString(), anyString(), anyLong(), anyString());
		assertThat(jdbcTemplate.queryForObject(
				"SELECT count(*) FROM account_ban_refunds WHERE order_id = ? AND next_attempt_at IS NULL",
				Integer.class, orderId)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("""
				SELECT count(*) FROM events WHERE user_id = ?
				AND event_name IN ('subscription_ended', 'subscription_refunded')
				""", Integer.class, author)).isZero();

		when(tossPaymentsAdapter.findPaymentKeyForFullCancellation(orderId, 9900L)).thenReturn(Optional.empty());
		jdbcTemplate.update("UPDATE account_ban_refunds SET next_attempt_at = ? WHERE order_id = ?",
				Timestamp.valueOf(LocalDateTime.now(clock)), orderId);
		refunds.runDueRefunds();
		awaitEventWrites();

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM account_ban_refunds WHERE order_id = ?",
				Integer.class, orderId)).isZero();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT count(*) FROM events WHERE event_name = 'subscription_refunded' AND user_id = ?",
				Integer.class, author)).isEqualTo(1);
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
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'subscription_refunded' AND user_id = ?", Integer.class,
				userId)).isEqualTo(1);
		verify(tossPaymentsAdapter).cancelPayment(eq(paymentKey), anyString(), eq(9900L),
				eq("account-ban-refund-" + orderId(userId)));
	}

	private String orderId(Long userId) {
		return jdbcTemplate.queryForObject("SELECT order_id FROM subscription_payments WHERE user_id = ? ORDER BY id DESC LIMIT 1",
				String.class, userId);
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
		when(tossPaymentsAdapter.findPaymentKeyForFullCancellation(orderId(userId), 9900L))
				.thenReturn(Optional.of("pay-" + customerKey));
	}
}
