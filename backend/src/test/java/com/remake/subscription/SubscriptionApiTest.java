package com.remake.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.quota.application.port.in.ConsumeMealPlanQuotaUseCase;
import com.remake.quota.application.port.in.ConsumeRecipeQuotaUseCase;
import com.remake.support.IntegrationTestSupport;
import com.remake.support.MutableClock;
import com.remake.subscription.application.port.in.EndSubscriptionForWithdrawalUseCase;
import com.remake.subscription.application.port.in.RunSubscriptionAutoPaymentUseCase;
import com.remake.subscription.application.port.out.TossBillingPort;
import com.remake.subscription.domain.Subscription;
import com.remake.user.domain.AuthProvider;

import tools.jackson.databind.json.JsonMapper;

class SubscriptionApiTest extends IntegrationTestSupport {

	@Autowired
	private EndSubscriptionForWithdrawalUseCase endSubscriptionForWithdrawalUseCase;

	@Autowired
	private ConsumeRecipeQuotaUseCase consumeRecipeQuotaUseCase;

	@Autowired
	private ConsumeMealPlanQuotaUseCase consumeMealPlanQuotaUseCase;

	@Autowired
	private RunSubscriptionAutoPaymentUseCase runSubscriptionAutoPaymentUseCase;

	private MockHttpServletRequestBuilder asUser(Long userId, MockHttpServletRequestBuilder builder) {
		return builder.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId);
	}

	@Test
	void 탈퇴_유스케이스만_호출해도_구독이_종료된다() throws Exception {
		Long userId = createUser();
		startSubscription(userId, "auth-end-only", "cust-end-only");

		endSubscriptionForWithdrawalUseCase.endForWithdrawal(userId);

		assertThat(jdbcTemplate.queryForObject("SELECT status FROM subscriptions WHERE user_id = ?", String.class,
				userId)).isEqualTo("ENDED");
		assertThat(jdbcTemplate.queryForObject("SELECT plan FROM users WHERE id = ?", String.class, userId))
				.isEqualTo("BASIC");
	}

	@Test
	void 구독이_없으면_NONE과_다음_결제일을_돌려준다() throws Exception {
		Long userId = createUser();

		mockMvc.perform(asUser(userId, get("/api/v1/user/subscription")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("NONE"))
				.andExpect(jsonPath("$.price").value(9900))
				.andExpect(jsonPath("$.nextBillingDate").value("2026-04-04"))
				.andExpect(jsonPath("$.currentPeriodEnd").doesNotExist());
	}

	@Test
	void 카드_등록_준비는_customerKey와_금액을_준다() throws Exception {
		Long userId = createUser();

		mockMvc.perform(asUser(userId, post("/api/v1/user/subscription/billing-auth")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.customerKey").isNotEmpty())
				.andExpect(jsonPath("$.orderName").value(Subscription.ORDER_NAME))
				.andExpect(jsonPath("$.amount").value(9900));
	}

	@Test
	void 첫_결제가_성공하면_ACTIVE와_PREMIUM이_된다() throws Exception {
		Long userId = createUser();
		when(tossPaymentsAdapter.issueBillingKey(eq("auth-ok"), anyString()))
				.thenReturn(new TossBillingPort.IssuedBillingKey("billing-plain"));
		when(tossPaymentsAdapter.charge(eq("billing-plain"), anyString(), anyString(), anyString(), eq(9900L)))
				.thenReturn(new TossBillingPort.ChargedPayment("pay-1", 9900L));

		String billingAuthBody = mockMvc.perform(asUser(userId, post("/api/v1/user/subscription/billing-auth")))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		String key = JsonMapper.builder().build().readTree(billingAuthBody).get("customerKey").asString();

		mockMvc.perform(asUser(userId, post("/api/v1/user/subscription"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "authKey": "auth-ok", "customerKey": "%s" }
								""".formatted(key)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("ACTIVE"))
				.andExpect(jsonPath("$.price").value(9900))
				.andExpect(jsonPath("$.nextBillingDate").value("2026-04-04"));

		assertThat(jdbcTemplate.queryForObject("SELECT plan FROM users WHERE id = ?", String.class, userId))
				.isEqualTo("PREMIUM");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM subscriptions WHERE user_id = ? AND status = 'ACTIVE'", Integer.class, userId))
						.isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM subscription_payments WHERE user_id = ? AND status = 'DONE'", Integer.class,
				userId)).isEqualTo(1);
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'subscription_started' AND user_id = ?", Integer.class,
				userId)).isEqualTo(1);
	}

	@Test
	void 이미_구독_중이면_ALREADY_SUBSCRIBED다() throws Exception {
		Long userId = createUser();
		startSubscription(userId, "auth-dup", "cust-dup");

		mockMvc.perform(asUser(userId, post("/api/v1/user/subscription/billing-auth")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ALREADY_SUBSCRIBED"));
	}

	@Test
	void 결제가_거절되면_구독이_생기지_않는다() throws Exception {
		Long userId = createUser();
		when(tossPaymentsAdapter.issueBillingKey(anyString(), anyString()))
				.thenReturn(new TossBillingPort.IssuedBillingKey("billing-plain"));
		when(tossPaymentsAdapter.charge(anyString(), anyString(), anyString(), anyString(), anyLong()))
				.thenThrow(new BusinessException(ErrorCode.PAYMENT_FAILED, ErrorCode.PAYMENT_FAILED.getMessage(),
						Map.of("reason", "한도 초과")));

		mockMvc.perform(asUser(userId, post("/api/v1/user/subscription"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "authKey": "auth-fail", "customerKey": "cust-fail" }
								"""))
				.andExpect(status().isPaymentRequired())
				.andExpect(jsonPath("$.code").value("PAYMENT_FAILED"));

		assertThat(jdbcTemplate.queryForObject("SELECT plan FROM users WHERE id = ?", String.class, userId))
				.isEqualTo("BASIC");
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM subscriptions WHERE user_id = ?", Integer.class,
				userId)).isEqualTo(0);
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'subscription_payment_failed' AND user_id = ?",
				Integer.class, userId)).isEqualTo(1);
	}

	@Test
	void 동시에_구독을_시작하면_한_번만_결제하고_나머지는_ALREADY_SUBSCRIBED다() throws Exception {
		Long userId = createUser();
		CountDownLatch charging = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		when(tossPaymentsAdapter.issueBillingKey(anyString(), anyString()))
				.thenAnswer(invocation -> new TossBillingPort.IssuedBillingKey("billing-" + invocation.getArgument(1)));
		when(tossPaymentsAdapter.charge(anyString(), anyString(), anyString(), anyString(), eq(9900L)))
				.thenAnswer(invocation -> {
					charging.countDown();
					release.await(15, TimeUnit.SECONDS);
					return new TossBillingPort.ChargedPayment("pay-" + invocation.getArgument(1), 9900L);
				});

		try (var executor = Executors.newSingleThreadExecutor()) {
			Future<Integer> first = executor.submit(() -> mockMvc
					.perform(startRequest(userId, "auth-concurrent", "cust-concurrent-a"))
					.andReturn().getResponse().getStatus());
			try {
				assertThat(charging.await(15, TimeUnit.SECONDS)).isTrue();
				// 첫 요청이 결제 중일 때 같은 customerKey와 다른 customerKey로 다시 보낸다
				mockMvc.perform(startRequest(userId, "auth-concurrent", "cust-concurrent-a"))
						.andExpect(status().isConflict())
						.andExpect(jsonPath("$.code").value("ALREADY_SUBSCRIBED"));
				mockMvc.perform(startRequest(userId, "auth-concurrent-b", "cust-concurrent-b"))
						.andExpect(status().isConflict())
						.andExpect(jsonPath("$.code").value("ALREADY_SUBSCRIBED"));
			} finally {
				release.countDown();
			}
			assertThat(first.get(15, TimeUnit.SECONDS)).isEqualTo(201);
		}

		verify(tossPaymentsAdapter, times(1)).issueBillingKey(anyString(), anyString());
		verify(tossPaymentsAdapter, times(1)).charge(anyString(), anyString(), anyString(), anyString(), anyLong());
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM subscriptions WHERE user_id = ?", Integer.class,
				userId)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM subscription_payments WHERE user_id = ?",
				Integer.class, userId)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT plan FROM users WHERE id = ?", String.class, userId))
				.isEqualTo("PREMIUM");
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'subscription_started' AND user_id = ?", Integer.class,
				userId)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'subscription_payment_failed' AND user_id = ?",
				Integer.class, userId)).isEqualTo(0);
	}

	@Test
	void 결제_뒤_구독_저장이_실패하면_결제를_취소하고_ALREADY_SUBSCRIBED다() throws Exception {
		Long userId = createUser();
		when(tossPaymentsAdapter.issueBillingKey(anyString(), anyString()))
				.thenReturn(new TossBillingPort.IssuedBillingKey("billing-plain"));
		when(tossPaymentsAdapter.charge(anyString(), anyString(), anyString(), anyString(), eq(9900L)))
				.thenAnswer(invocation -> {
					// 결제 승인 직후, 다른 연결에서 같은 회원의 구독이 먼저 저장된 상황을 만든다
					try (var executor = Executors.newSingleThreadExecutor()) {
						executor.submit(() -> jdbcTemplate.update("""
								INSERT INTO subscriptions (user_id, status, customer_key, billing_key, price,
								    current_period_start, next_billing_date, created_at, updated_at)
								VALUES (?, 'ACTIVE', 'cust-other-path', 'enc', 9900, DATE '2026-03-04',
								    DATE '2026-04-04', now(), now())
								""", userId)).get(15, TimeUnit.SECONDS);
					}
					return new TossBillingPort.ChargedPayment("pay-orphan", 9900L);
				});

		mockMvc.perform(startRequest(userId, "auth-orphan", "cust-orphan"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ALREADY_SUBSCRIBED"));

		verify(tossPaymentsAdapter).cancelPayment(eq("pay-orphan"), anyString(), eq(9900L));
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM subscriptions WHERE customer_key = 'cust-orphan'",
				Integer.class)).isEqualTo(0);
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM subscription_payments WHERE user_id = ?",
				Integer.class, userId)).isEqualTo(0);
		assertThat(jdbcTemplate.queryForObject("SELECT plan FROM users WHERE id = ?", String.class, userId))
				.isEqualTo("BASIC");
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'subscription_started' AND user_id = ?", Integer.class,
				userId)).isEqualTo(0);
	}

	@Test
	void 결제가_거절된_뒤에는_다시_구독을_시작할_수_있다() throws Exception {
		Long userId = createUser();
		when(tossPaymentsAdapter.issueBillingKey(anyString(), anyString()))
				.thenReturn(new TossBillingPort.IssuedBillingKey("billing-plain"));
		when(tossPaymentsAdapter.charge(anyString(), anyString(), anyString(), anyString(), eq(9900L)))
				.thenThrow(new BusinessException(ErrorCode.PAYMENT_FAILED))
				.thenReturn(new TossBillingPort.ChargedPayment("pay-retry", 9900L));

		mockMvc.perform(startRequest(userId, "auth-retry", "cust-retry-1"))
				.andExpect(status().isPaymentRequired())
				.andExpect(jsonPath("$.code").value("PAYMENT_FAILED"));
		mockMvc.perform(startRequest(userId, "auth-retry", "cust-retry-2"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("ACTIVE"));
	}

	@Test
	void 해지_예약은_idempotent하고_혜택을_유지한다() throws Exception {
		Long userId = createUser();
		startSubscription(userId, "auth-cancel", "cust-cancel");

		mockMvc.perform(asUser(userId, post("/api/v1/user/subscription/cancel")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CANCELED"))
				.andExpect(jsonPath("$.currentPeriodEnd").value("2026-04-03"));

		mockMvc.perform(asUser(userId, post("/api/v1/user/subscription/cancel")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CANCELED"));

		assertThat(jdbcTemplate.queryForObject("SELECT plan FROM users WHERE id = ?", String.class, userId))
				.isEqualTo("PREMIUM");
	}

	@Test
	void 자동_결제가_성공하면_한달_연장되고_E86을_남긴다() throws Exception {
		Long userId = createUser();
		startSubscription(userId, "auth-renew-ok", "cust-renew-ok");
		clock.setNow(ZonedDateTime.of(2026, 4, 4, 3, 10, 0, 0, MutableClock.ZONE));
		when(tossPaymentsAdapter.charge(eq("billing-cust-renew-ok"), eq("cust-renew-ok"), anyString(), anyString(),
				eq(9900L))).thenReturn(new TossBillingPort.ChargedPayment("pay-renew-1", 9900L));

		assertThat(runSubscriptionAutoPaymentUseCase.runDueSubscriptions()).isEqualTo(1);

		assertThat(jdbcTemplate.queryForObject("SELECT status FROM subscriptions WHERE user_id = ?", String.class, userId))
				.isEqualTo("ACTIVE");
		assertThat(jdbcTemplate.queryForObject("SELECT current_period_start FROM subscriptions WHERE user_id = ?",
				LocalDate.class, userId)).isEqualTo(LocalDate.of(2026, 4, 4));
		assertThat(jdbcTemplate.queryForObject("SELECT next_billing_date FROM subscriptions WHERE user_id = ?",
				LocalDate.class, userId)).isEqualTo(LocalDate.of(2026, 5, 4));
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM subscription_payments WHERE user_id = ? AND status = 'DONE'", Integer.class, userId))
				.isEqualTo(2);
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'subscription_renewed' AND user_id = ?", Integer.class,
				userId)).isEqualTo(1);
		String props = jdbcTemplate.queryForObject(
				"SELECT properties::text FROM events WHERE event_name = 'subscription_renewed' AND user_id = ?",
				String.class, userId);
		assertThat(props).contains("\"payment_amount\": 9900").contains("\"renewal_count\": 1");
	}

	@Test
	void 해지_예약된_구독은_청구일에_결제없이_종료된다() throws Exception {
		Long userId = createUser();
		startSubscription(userId, "auth-renew-cancel", "cust-renew-cancel");
		mockMvc.perform(asUser(userId, post("/api/v1/user/subscription/cancel")))
				.andExpect(status().isOk());
		clearInvocations(tossPaymentsAdapter);
		clock.setNow(ZonedDateTime.of(2026, 4, 4, 3, 10, 0, 0, MutableClock.ZONE));

		assertThat(runSubscriptionAutoPaymentUseCase.runDueSubscriptions()).isEqualTo(1);

		verify(tossPaymentsAdapter, never()).charge(eq("billing-cust-renew-cancel"), eq("cust-renew-cancel"), anyString(),
				anyString(), anyLong());
		assertThat(jdbcTemplate.queryForObject("SELECT status FROM subscriptions WHERE user_id = ?", String.class, userId))
				.isEqualTo("ENDED");
		assertThat(jdbcTemplate.queryForObject("SELECT billing_key FROM subscriptions WHERE user_id = ?", String.class,
				userId)).isNull();
		assertThat(jdbcTemplate.queryForObject("SELECT plan FROM users WHERE id = ?", String.class, userId))
				.isEqualTo("BASIC");
		awaitEventWrites();
		String props = jdbcTemplate.queryForObject(
				"SELECT properties::text FROM events WHERE event_name = 'subscription_ended' AND user_id = ? ORDER BY id DESC LIMIT 1",
				String.class, userId);
		assertThat(props).contains("\"end_reason\": \"canceled\"");
	}

	@Test
	void 자동_결제가_실패하면_FAILED_기록을_남기고_즉시_종료한다() throws Exception {
		Long userId = createUser();
		startSubscription(userId, "auth-renew-fail", "cust-renew-fail");
		clock.setNow(ZonedDateTime.of(2026, 4, 4, 3, 10, 0, 0, MutableClock.ZONE));
		when(tossPaymentsAdapter.charge(eq("billing-cust-renew-fail"), eq("cust-renew-fail"), anyString(), anyString(),
				eq(9900L))).thenThrow(new BusinessException(ErrorCode.PAYMENT_FAILED));

		assertThat(runSubscriptionAutoPaymentUseCase.runDueSubscriptions()).isEqualTo(1);

		assertThat(jdbcTemplate.queryForObject("SELECT status FROM subscriptions WHERE user_id = ?", String.class, userId))
				.isEqualTo("ENDED");
		assertThat(jdbcTemplate.queryForObject("SELECT plan FROM users WHERE id = ?", String.class, userId))
				.isEqualTo("BASIC");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM subscription_payments WHERE user_id = ? AND status = 'FAILED'", Integer.class, userId))
				.isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT period_start FROM subscription_payments WHERE user_id = ? AND status = 'FAILED'", LocalDate.class,
				userId)).isEqualTo(LocalDate.of(2026, 4, 4));
		assertThat(jdbcTemplate.queryForObject(
				"SELECT period_end FROM subscription_payments WHERE user_id = ? AND status = 'FAILED'", LocalDate.class,
				userId)).isEqualTo(LocalDate.of(2026, 5, 4));
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'subscription_payment_failed' AND user_id = ?",
				Integer.class, userId)).isEqualTo(1);
		String endedProps = jdbcTemplate.queryForObject(
				"SELECT properties::text FROM events WHERE event_name = 'subscription_ended' AND user_id = ? ORDER BY id DESC LIMIT 1",
				String.class, userId);
		assertThat(endedProps).contains("\"end_reason\": \"canceled\"");
	}

	@Test
	void 청구일을_놓쳐도_오늘_이전에_도래한_구독을_결제한다() throws Exception {
		Long userId = createUser();
		startSubscription(userId, "auth-renew-missed", "cust-renew-missed");
		// 청구일 4/4을 건너뛰고 4/5에 실행
		clock.setNow(ZonedDateTime.of(2026, 4, 5, 3, 10, 0, 0, MutableClock.ZONE));
		when(tossPaymentsAdapter.charge(eq("billing-cust-renew-missed"), eq("cust-renew-missed"), anyString(), anyString(),
				eq(9900L))).thenReturn(new TossBillingPort.ChargedPayment("pay-renew-missed", 9900L));

		assertThat(runSubscriptionAutoPaymentUseCase.runDueSubscriptions()).isEqualTo(1);

		assertThat(jdbcTemplate.queryForObject("SELECT current_period_start FROM subscriptions WHERE user_id = ?",
				LocalDate.class, userId)).isEqualTo(LocalDate.of(2026, 4, 4));
		assertThat(jdbcTemplate.queryForObject("SELECT next_billing_date FROM subscriptions WHERE user_id = ?",
				LocalDate.class, userId)).isEqualTo(LocalDate.of(2026, 5, 4));
	}

	@Test
	void 청구_응답이_없어도_orderId로_승인된_결제면_연장한다() throws Exception {
		Long userId = createUser();
		startSubscription(userId, "auth-renew-recover", "cust-renew-recover");
		clock.setNow(ZonedDateTime.of(2026, 4, 4, 3, 10, 0, 0, MutableClock.ZONE));
		String orderId = "sub_renew_" + jdbcTemplate.queryForObject(
				"SELECT id FROM subscriptions WHERE user_id = ?", Long.class, userId) + "_20260404";
		when(tossPaymentsAdapter.charge(eq("billing-cust-renew-recover"), eq("cust-renew-recover"), eq(orderId),
				anyString(), eq(9900L))).thenThrow(new RuntimeException("timeout"));
		when(tossPaymentsAdapter.findPaidByOrderId(orderId))
				.thenReturn(Optional.of(new TossBillingPort.ChargedPayment("pay-recover", 9900L)));

		assertThat(runSubscriptionAutoPaymentUseCase.runDueSubscriptions()).isEqualTo(1);

		assertThat(jdbcTemplate.queryForObject("SELECT status FROM subscriptions WHERE user_id = ?", String.class, userId))
				.isEqualTo("ACTIVE");
		assertThat(jdbcTemplate.queryForObject("SELECT next_billing_date FROM subscriptions WHERE user_id = ?",
				LocalDate.class, userId)).isEqualTo(LocalDate.of(2026, 5, 4));
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM subscription_payments WHERE user_id = ? AND status = 'DONE'", Integer.class, userId))
				.isEqualTo(2);
	}

	@Test
	void 한_구독_처리_예외가_다른_구독_자동_결제를_막지_않는다() throws Exception {
		Long firstUserId = createUser(AuthProvider.KAKAO, "kakao-renew-iso-1");
		Long secondUserId = createUser(AuthProvider.KAKAO, "kakao-renew-iso-2");
		startSubscription(firstUserId, "auth-renew-iso-1", "cust-renew-iso-1");
		startSubscription(secondUserId, "auth-renew-iso-2", "cust-renew-iso-2");
		clock.setNow(ZonedDateTime.of(2026, 4, 4, 3, 10, 0, 0, MutableClock.ZONE));
		Long firstSubId = jdbcTemplate.queryForObject("SELECT id FROM subscriptions WHERE user_id = ?", Long.class,
				firstUserId);
		String firstOrderId = "sub_renew_" + firstSubId + "_20260404";
		// 청구 응답 불확실 + 주문 조회도 실패 → 바깥 catch로 격리, 구독은 유지
		when(tossPaymentsAdapter.charge(eq("billing-cust-renew-iso-1"), eq("cust-renew-iso-1"), eq(firstOrderId),
				anyString(), eq(9900L))).thenThrow(new IllegalStateException("timeout"));
		when(tossPaymentsAdapter.findPaidByOrderId(firstOrderId))
				.thenThrow(new BusinessException(ErrorCode.PAYMENT_UPSTREAM_ERROR));
		when(tossPaymentsAdapter.charge(eq("billing-cust-renew-iso-2"), eq("cust-renew-iso-2"), anyString(), anyString(),
				eq(9900L))).thenReturn(new TossBillingPort.ChargedPayment("pay-iso-2", 9900L));

		assertThat(runSubscriptionAutoPaymentUseCase.runDueSubscriptions()).isEqualTo(1);

		assertThat(jdbcTemplate.queryForObject("SELECT status FROM subscriptions WHERE user_id = ?", String.class,
				firstUserId)).isEqualTo("ACTIVE");
		assertThat(jdbcTemplate.queryForObject("SELECT status FROM subscriptions WHERE user_id = ?", String.class,
				secondUserId)).isEqualTo("ACTIVE");
		assertThat(jdbcTemplate.queryForObject("SELECT next_billing_date FROM subscriptions WHERE user_id = ?",
				LocalDate.class, secondUserId)).isEqualTo(LocalDate.of(2026, 5, 4));
	}

	@Test
	void 주문_조회가_실패하면_구독을_종료하지_않는다() throws Exception {
		Long userId = createUser();
		startSubscription(userId, "auth-renew-lookup-fail", "cust-renew-lookup-fail");
		clock.setNow(ZonedDateTime.of(2026, 4, 4, 3, 10, 0, 0, MutableClock.ZONE));
		String orderId = "sub_renew_" + jdbcTemplate.queryForObject(
				"SELECT id FROM subscriptions WHERE user_id = ?", Long.class, userId) + "_20260404";
		when(tossPaymentsAdapter.charge(eq("billing-cust-renew-lookup-fail"), eq("cust-renew-lookup-fail"), eq(orderId),
				anyString(), eq(9900L))).thenThrow(new BusinessException(ErrorCode.PAYMENT_UPSTREAM_ERROR));
		when(tossPaymentsAdapter.findPaidByOrderId(orderId))
				.thenThrow(new BusinessException(ErrorCode.PAYMENT_UPSTREAM_ERROR));

		assertThat(runSubscriptionAutoPaymentUseCase.runDueSubscriptions()).isZero();

		assertThat(jdbcTemplate.queryForObject("SELECT status FROM subscriptions WHERE user_id = ?", String.class, userId))
				.isEqualTo("ACTIVE");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM subscription_payments WHERE user_id = ? AND status = 'FAILED'", Integer.class, userId))
				.isZero();
	}

	@Test
	void 청구_타임아웃_후_주문이_없으면_실패로_확정한다() throws Exception {
		Long userId = createUser();
		startSubscription(userId, "auth-renew-timeout-404", "cust-renew-timeout-404");
		clock.setNow(ZonedDateTime.of(2026, 4, 4, 3, 10, 0, 0, MutableClock.ZONE));
		String orderId = "sub_renew_" + jdbcTemplate.queryForObject(
				"SELECT id FROM subscriptions WHERE user_id = ?", Long.class, userId) + "_20260404";
		when(tossPaymentsAdapter.charge(eq("billing-cust-renew-timeout-404"), eq("cust-renew-timeout-404"), eq(orderId),
				anyString(), eq(9900L))).thenThrow(new RuntimeException("timeout"));
		when(tossPaymentsAdapter.findPaidByOrderId(orderId)).thenReturn(Optional.empty());

		assertThat(runSubscriptionAutoPaymentUseCase.runDueSubscriptions()).isEqualTo(1);

		assertThat(jdbcTemplate.queryForObject("SELECT status FROM subscriptions WHERE user_id = ?", String.class, userId))
				.isEqualTo("ENDED");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM subscription_payments WHERE user_id = ? AND status = 'FAILED'", Integer.class, userId))
				.isEqualTo(1);
	}

	@Test
	void 승인_직후_구독_상태가_바뀌면_결제를_취소한다() throws Exception {
		Long userId = createUser();
		startSubscription(userId, "auth-renew-orphan", "cust-renew-orphan");
		clock.setNow(ZonedDateTime.of(2026, 4, 4, 3, 10, 0, 0, MutableClock.ZONE));
		when(tossPaymentsAdapter.charge(eq("billing-cust-renew-orphan"), eq("cust-renew-orphan"), anyString(), anyString(),
				eq(9900L))).thenAnswer(invocation -> {
					jdbcTemplate.update("UPDATE subscriptions SET status = 'CANCELED' WHERE user_id = ?", userId);
					return new TossBillingPort.ChargedPayment("pay-orphan", 9900L);
				});

		assertThat(runSubscriptionAutoPaymentUseCase.runDueSubscriptions()).isEqualTo(1);

		verify(tossPaymentsAdapter).cancelPayment(eq("pay-orphan"), anyString(), eq(9900L));
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM subscription_payments WHERE user_id = ? AND status = 'DONE'", Integer.class, userId))
				.isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT status FROM subscriptions WHERE user_id = ?", String.class, userId))
				.isEqualTo("CANCELED");
	}

	@Test
	void 같은_청구일에_다시_실행해도_중복_결제하지_않는다() throws Exception {
		Long userId = createUser();
		startSubscription(userId, "auth-renew-once", "cust-renew-once");
		clock.setNow(ZonedDateTime.of(2026, 4, 4, 3, 10, 0, 0, MutableClock.ZONE));
		when(tossPaymentsAdapter.charge(eq("billing-cust-renew-once"), eq("cust-renew-once"), anyString(), anyString(),
				eq(9900L))).thenReturn(new TossBillingPort.ChargedPayment("pay-renew-once", 9900L));

		assertThat(runSubscriptionAutoPaymentUseCase.runDueSubscriptions()).isEqualTo(1);
		assertThat(runSubscriptionAutoPaymentUseCase.runDueSubscriptions()).isZero();

		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM subscription_payments WHERE user_id = ? AND status = 'DONE'", Integer.class, userId))
				.isEqualTo(2);
	}

	@Test
	void 탈퇴하면_구독이_ENDED가_되고_결제_기록은_파기된다() throws Exception {
		// AUTH-56 / #350: 탈퇴 시 구독 ENDED + subscription_payments 파기(#339 문서).
		Long userId = createUser(AuthProvider.KAKAO, "kakao-sub-del");
		jdbcTemplate.update("UPDATE users SET email = ? WHERE id = ?", "sub-del@example.com", userId);
		startSubscription(userId, "auth-del", "cust-del");
		assertThat(jdbcTemplate.queryForObject("SELECT status FROM subscriptions WHERE user_id = ?", String.class, userId))
				.isEqualTo("ACTIVE");
		assertThat(jdbcTemplate.queryForObject("SELECT plan FROM users WHERE id = ?", String.class, userId))
				.isEqualTo("PREMIUM");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM subscription_payments WHERE user_id = ?", Integer.class, userId)).isEqualTo(1);

		AtomicReference<String> code = new AtomicReference<>();
		doAnswer(invocation -> {
			code.set(invocation.getArgument(1));
			return null;
		}).when(deletionCodeMailAdapter).send(anyString(), anyString());

		mockMvc.perform(asUser(userId, post("/api/v1/user/account/deletion-code")))
				.andExpect(status().isCreated());

		mockMvc.perform(asUser(userId, post("/api/v1/user/account/deletion"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "method": "EMAIL_CODE", "code": "%s" }
								""".formatted(code.get())))
				.andExpect(status().isNoContent());

		assertThat(jdbcTemplate.queryForObject("SELECT status FROM subscriptions WHERE user_id = ?", String.class,
				userId)).isEqualTo("ENDED");
		assertThat(jdbcTemplate.queryForObject("SELECT billing_key FROM subscriptions WHERE user_id = ?", String.class,
				userId)).isNull();
		assertThat(jdbcTemplate.queryForObject("SELECT plan FROM users WHERE id = ?", String.class, userId))
				.isEqualTo("BASIC");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM subscription_payments WHERE user_id = ?", Integer.class, userId)).isZero();
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'subscription_ended' AND user_id = ?", Integer.class,
				userId)).isEqualTo(1);
	}

	@Test
	void 혜택_미사용_7일_안이면_전액_환불된다() throws Exception {
		Long userId = createUser();
		startSubscription(userId, "auth-refund-ok", "cust-refund-ok");
		// BASIC 일일 한도(2)까지는 써도 환불 가능
		consumeRecipeQuotaUseCase.consumeRecipeQuota(userId);
		consumeRecipeQuotaUseCase.consumeRecipeQuota(userId);

		mockMvc.perform(asUser(userId, post("/api/v1/user/subscription/refund")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("NONE"));

		verify(tossPaymentsAdapter).cancelPayment(eq("pay-cust-refund-ok"), anyString(), eq(9900L));
		assertThat(jdbcTemplate.queryForObject("SELECT status FROM subscriptions WHERE user_id = ?", String.class,
				userId)).isEqualTo("ENDED");
		assertThat(jdbcTemplate.queryForObject("SELECT billing_key FROM subscriptions WHERE user_id = ?", String.class,
				userId)).isNull();
		assertThat(jdbcTemplate.queryForObject("SELECT plan FROM users WHERE id = ?", String.class, userId))
				.isEqualTo("BASIC");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM subscription_payments WHERE user_id = ?", Integer.class, userId)).isEqualTo(1);
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'subscription_refunded' AND user_id = ?", Integer.class,
				userId)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE event_name = 'subscription_ended' AND user_id = ?", Integer.class,
				userId)).isZero();
		String refundProps = jdbcTemplate.queryForObject(
				"SELECT properties::text FROM events WHERE event_name = 'subscription_refunded' AND user_id = ?",
				String.class, userId);
		assertThat(refundProps).contains("\"payment_amount\": 9900").contains("\"refund_amount\": 9900");
	}

	@Test
	void 결제_7일이_지나면_환불할_수_없다() throws Exception {
		Long userId = createUser();
		startSubscription(userId, "auth-refund-late", "cust-refund-late");
		clock.setNow(ZonedDateTime.of(2026, 3, 11, 10, 0, 0, 0, MutableClock.ZONE));

		mockMvc.perform(asUser(userId, post("/api/v1/user/subscription/refund")))
				.andExpect(status().isUnprocessableEntity())
				.andExpect(jsonPath("$.code").value("REFUND_NOT_ELIGIBLE"))
				.andExpect(jsonPath("$.details.reason").value("WINDOW_EXPIRED"));

		verify(tossPaymentsAdapter, never()).cancelPayment(anyString(), anyString(), anyLong());
		assertThat(jdbcTemplate.queryForObject("SELECT status FROM subscriptions WHERE user_id = ?", String.class,
				userId)).isEqualTo("ACTIVE");
		assertThat(jdbcTemplate.queryForObject("SELECT plan FROM users WHERE id = ?", String.class, userId))
				.isEqualTo("PREMIUM");
	}

	@Test
	void 식단표를_만들었으면_환불할_수_없다() throws Exception {
		Long userId = createUser();
		startSubscription(userId, "auth-refund-meal", "cust-refund-meal");
		consumeMealPlanQuotaUseCase.consumeMealPlanQuota(userId);

		mockMvc.perform(asUser(userId, post("/api/v1/user/subscription/refund")))
				.andExpect(status().isUnprocessableEntity())
				.andExpect(jsonPath("$.code").value("REFUND_NOT_ELIGIBLE"))
				.andExpect(jsonPath("$.details.reason").value("BENEFIT_USED"));

		verify(tossPaymentsAdapter, never()).cancelPayment(anyString(), anyString(), anyLong());
	}

	@Test
	void BASIC_일일_한도를_넘는_레시피를_만들면_환불할_수_없다() throws Exception {
		Long userId = createUser();
		startSubscription(userId, "auth-refund-recipe", "cust-refund-recipe");
		consumeRecipeQuotaUseCase.consumeRecipeQuota(userId);
		consumeRecipeQuotaUseCase.consumeRecipeQuota(userId);
		consumeRecipeQuotaUseCase.consumeRecipeQuota(userId);

		mockMvc.perform(asUser(userId, post("/api/v1/user/subscription/refund")))
				.andExpect(status().isUnprocessableEntity())
				.andExpect(jsonPath("$.code").value("REFUND_NOT_ELIGIBLE"))
				.andExpect(jsonPath("$.details.reason").value("BENEFIT_USED"));

		verify(tossPaymentsAdapter, never()).cancelPayment(anyString(), anyString(), anyLong());
	}

	@Test
	void 보상_횟수만_더_써도_환불할_수_있다() throws Exception {
		// 보상(grant_id)은 BASIC도 쓰므로 프리미엄 혜택이 아니다(#354 리뷰).
		Long userId = createUser();
		startSubscription(userId, "auth-refund-bonus", "cust-refund-bonus");
		jdbcTemplate.update("""
				INSERT INTO generation_quota_grants
				(user_id, shared_recipe_id, week_start, rank_no, amount, remaining, expires_at, created_at)
				VALUES (?, NULL, ?, 3, 3, 2, ?, ?)
				""", userId, LocalDate.of(2026, 2, 23), LocalDateTime.of(2026, 3, 31, 0, 0),
				LocalDateTime.of(2026, 3, 4, 10, 0));
		Long grantId = jdbcTemplate.queryForObject(
				"SELECT id FROM generation_quota_grants WHERE user_id = ?", Long.class, userId);
		LocalDateTime afterPay = LocalDateTime.of(2026, 3, 4, 10, 1);
		jdbcTemplate.update("""
				INSERT INTO usage_logs (user_id, type, grant_id, created_at) VALUES
				(?, 'RECIPE', NULL, ?),
				(?, 'RECIPE', NULL, ?),
				(?, 'RECIPE', ?, ?),
				(?, 'RECIPE', ?, ?)
				""", userId, afterPay, userId, afterPay, userId, grantId, afterPay, userId, grantId, afterPay);

		mockMvc.perform(asUser(userId, post("/api/v1/user/subscription/refund")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("NONE"));

		verify(tossPaymentsAdapter).cancelPayment(eq("pay-cust-refund-bonus"), anyString(), eq(9900L));
	}

	@Test
	void 토스_취소가_실패하면_구독은_유지된다() throws Exception {
		Long userId = createUser();
		startSubscription(userId, "auth-refund-toss", "cust-refund-toss");
		doThrow(new BusinessException(ErrorCode.PAYMENT_UPSTREAM_ERROR)).when(tossPaymentsAdapter)
				.cancelPayment(anyString(), anyString(), anyLong());

		mockMvc.perform(asUser(userId, post("/api/v1/user/subscription/refund")))
				.andExpect(status().isBadGateway())
				.andExpect(jsonPath("$.code").value("PAYMENT_UPSTREAM_ERROR"));

		assertThat(jdbcTemplate.queryForObject("SELECT status FROM subscriptions WHERE user_id = ?", String.class,
				userId)).isEqualTo("ACTIVE");
		assertThat(jdbcTemplate.queryForObject("SELECT plan FROM users WHERE id = ?", String.class, userId))
				.isEqualTo("PREMIUM");
	}

	@Test
	void 구독이_없으면_환불도_SUBSCRIPTION_NOT_FOUND다() throws Exception {
		Long userId = createUser();

		mockMvc.perform(asUser(userId, post("/api/v1/user/subscription/refund")))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("SUBSCRIPTION_NOT_FOUND"));
	}

	private MockHttpServletRequestBuilder startRequest(Long userId, String authKey, String customerKey) {
		return asUser(userId, post("/api/v1/user/subscription"))
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{ "authKey": "%s", "customerKey": "%s" }
						""".formatted(authKey, customerKey));
	}

	private void startSubscription(Long userId, String authKey, String customerKey) throws Exception {
		when(tossPaymentsAdapter.issueBillingKey(eq(authKey), eq(customerKey)))
				.thenReturn(new TossBillingPort.IssuedBillingKey("billing-" + customerKey));
		when(tossPaymentsAdapter.charge(eq("billing-" + customerKey), eq(customerKey), anyString(), anyString(),
				eq(9900L))).thenReturn(new TossBillingPort.ChargedPayment("pay-" + customerKey, 9900L));

		mockMvc.perform(asUser(userId, post("/api/v1/user/subscription"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "authKey": "%s", "customerKey": "%s" }
								""".formatted(authKey, customerKey)))
				.andExpect(status().isCreated());
	}
}
