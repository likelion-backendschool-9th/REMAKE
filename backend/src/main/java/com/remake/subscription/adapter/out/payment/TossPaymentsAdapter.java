package com.remake.subscription.adapter.out.payment;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.remake.global.config.TossPaymentsProperties;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.subscription.application.port.out.TossBillingPort;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;

/**
 * 토스 빌링키 발급·자동결제.
 * remake.toss.mock-enabled=true 이면 실제 HTTP 없이 가짜 키를 돌려준다(로컬).
 * 통합 테스트는 이 어댑터를 @MockitoBean으로 바꾼다.
 */
@Component
@RequiredArgsConstructor
public class TossPaymentsAdapter implements TossBillingPort {

	private final TossPaymentsProperties properties;
	private final RestClient.Builder restClientBuilder;

	@Override
	public IssuedBillingKey issueBillingKey(String authKey, String customerKey) {
		if (properties.mockEnabled()) {
			if (!StringUtils.hasText(authKey) || !StringUtils.hasText(customerKey)) {
				throw new BusinessException(ErrorCode.BILLING_AUTH_FAILED);
			}
			return new IssuedBillingKey("mock_billing_" + customerKey);
		}
		requireSecret();
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("authKey", authKey);
		body.put("customerKey", customerKey);
		try {
			JsonNode response = restClientBuilder.build().post()
					.uri(baseUrl() + "/v1/billing/authorizations/issue")
					.header("Authorization", authorizationHeader())
					.contentType(MediaType.APPLICATION_JSON)
					.body(body)
					.retrieve()
					.body(JsonNode.class);
			String billingKey = text(response, "billingKey");
			if (!StringUtils.hasText(billingKey)) {
				throw new BusinessException(ErrorCode.BILLING_AUTH_FAILED);
			}
			return new IssuedBillingKey(billingKey);
		} catch (RestClientResponseException ex) {
			throw mapIssueError(ex);
		} catch (RestClientException ex) {
			throw new BusinessException(ErrorCode.PAYMENT_UPSTREAM_ERROR);
		}
	}

	@Override
	public ChargedPayment charge(String billingKey, String customerKey, String orderId, String orderName, long amount) {
		if (properties.mockEnabled()) {
			if (!StringUtils.hasText(billingKey) || !StringUtils.hasText(customerKey)) {
				throw new BusinessException(ErrorCode.PAYMENT_FAILED);
			}
			if (billingKey.startsWith("mock_fail_")) {
				throw new BusinessException(ErrorCode.PAYMENT_FAILED, ErrorCode.PAYMENT_FAILED.getMessage(),
						Map.of("reason", "카드 한도를 초과했어요"));
			}
			return new ChargedPayment("mock_pay_" + UUID.randomUUID(), amount);
		}
		requireSecret();
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("customerKey", customerKey);
		body.put("amount", amount);
		body.put("orderId", orderId);
		body.put("orderName", orderName);
		try {
			JsonNode response = restClientBuilder.build().post()
					.uri(baseUrl() + "/v1/billing/{billingKey}", billingKey)
					.header("Authorization", authorizationHeader())
					.contentType(MediaType.APPLICATION_JSON)
					.body(body)
					.retrieve()
					.body(JsonNode.class);
			String paymentKey = text(response, "paymentKey");
			if (!StringUtils.hasText(paymentKey)) {
				throw new BusinessException(ErrorCode.PAYMENT_UPSTREAM_ERROR);
			}
			return new ChargedPayment(paymentKey, amount);
		} catch (RestClientResponseException ex) {
			throw mapChargeError(ex);
		} catch (RestClientException ex) {
			throw new BusinessException(ErrorCode.PAYMENT_UPSTREAM_ERROR);
		}
	}

	@Override
	public Optional<ChargedPayment> findPaidByOrderId(String orderId) {
		if (!StringUtils.hasText(orderId)) {
			return Optional.empty();
		}
		if (properties.mockEnabled()) {
			return Optional.empty();
		}
		requireSecret();
		try {
			JsonNode response = restClientBuilder.build().get()
					.uri(baseUrl() + "/v1/payments/orders/{orderId}", orderId)
					.header("Authorization", authorizationHeader())
					.retrieve()
					.body(JsonNode.class);
			String status = text(response, "status");
			String paymentKey = text(response, "paymentKey");
			if (!"DONE".equals(status) || !StringUtils.hasText(paymentKey)) {
				return Optional.empty();
			}
			long amount = amount(response);
			return Optional.of(new ChargedPayment(paymentKey, amount > 0 ? amount : 0L));
		} catch (RestClientResponseException ex) {
			if (ex.getStatusCode().value() == 404) {
				return Optional.empty();
			}
			throw new BusinessException(ErrorCode.PAYMENT_UPSTREAM_ERROR);
		} catch (RestClientException ex) {
			throw new BusinessException(ErrorCode.PAYMENT_UPSTREAM_ERROR);
		}
	}

	@Override
	public void cancelPayment(String paymentKey, String cancelReason, long cancelAmount) {
		cancelPayment(restClientBuilder.build(), paymentKey, cancelReason, cancelAmount, null);
	}

	@Override
	public void cancelPayment(String paymentKey, String cancelReason, long cancelAmount, String idempotencyKey) {
		cancelPayment(refundClient(), paymentKey, cancelReason, cancelAmount, idempotencyKey);
	}

	@Override
	public Optional<String> findPaymentKeyForFullCancellation(String orderId, long expectedAmount) {
		if (properties.mockEnabled()) {
			return Optional.of("mock_refund_" + orderId);
		}
		requireSecret();
		try {
			JsonNode payment = refundClient().get()
					.uri(baseUrl() + "/v1/payments/orders/{orderId}", orderId)
					.header("Authorization", authorizationHeader())
					.retrieve()
					.body(JsonNode.class);
			if (amount(payment) == expectedAmount && payment.hasNonNull("balanceAmount")
					&& payment.get("balanceAmount").isIntegralNumber()) {
				long balance = payment.get("balanceAmount").asLong();
				String status = text(payment, "status");
				if ("CANCELED".equals(status) && balance == 0L) {
					return Optional.empty();
				}
				String paymentKey = text(payment, "paymentKey");
				if ("DONE".equals(status) && balance == expectedAmount && StringUtils.hasText(paymentKey)) {
					return Optional.of(paymentKey);
				}
			}
			throw new BusinessException(ErrorCode.PAYMENT_UPSTREAM_ERROR);
		} catch (RestClientException ex) {
			throw new BusinessException(ErrorCode.PAYMENT_UPSTREAM_ERROR);
		}
	}

	private RestClient refundClient() {
		var requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(Duration.ofSeconds(5));
		requestFactory.setReadTimeout(Duration.ofSeconds(5));
		return restClientBuilder.clone().requestFactory(requestFactory).build();
	}

	private void cancelPayment(RestClient client, String paymentKey, String cancelReason, long cancelAmount,
			String idempotencyKey) {
		if (properties.mockEnabled()) {
			if (!StringUtils.hasText(paymentKey) || cancelAmount <= 0) {
				throw new BusinessException(ErrorCode.PAYMENT_UPSTREAM_ERROR);
			}
			if (paymentKey.startsWith("mock_fail_")) {
				throw new BusinessException(ErrorCode.PAYMENT_UPSTREAM_ERROR);
			}
			return;
		}
		requireSecret();
		if (!StringUtils.hasText(paymentKey)) {
			throw new BusinessException(ErrorCode.PAYMENT_UPSTREAM_ERROR);
		}
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("cancelReason", StringUtils.hasText(cancelReason) ? cancelReason : "청약 철회 전액 환불");
		body.put("cancelAmount", cancelAmount);
		try {
			var request = client.post()
					.uri(baseUrl() + "/v1/payments/{paymentKey}/cancel", paymentKey)
					.header("Authorization", authorizationHeader())
					.contentType(MediaType.APPLICATION_JSON);
			if (idempotencyKey != null) {
				request.header("Idempotency-Key", idempotencyKey);
			}
			request.body(body).retrieve().toBodilessEntity();
		} catch (RestClientResponseException ex) {
			throw mapCancelError(ex);
		} catch (RestClientException ex) {
			throw new BusinessException(ErrorCode.PAYMENT_UPSTREAM_ERROR);
		}
	}

	private BusinessException mapIssueError(RestClientResponseException ex) {
		HttpStatusCode status = ex.getStatusCode();
		if (status.is5xxServerError()) {
			return new BusinessException(ErrorCode.PAYMENT_UPSTREAM_ERROR);
		}
		return new BusinessException(ErrorCode.BILLING_AUTH_FAILED);
	}

	private BusinessException mapChargeError(RestClientResponseException ex) {
		HttpStatusCode status = ex.getStatusCode();
		if (status.is5xxServerError()) {
			return new BusinessException(ErrorCode.PAYMENT_UPSTREAM_ERROR);
		}
		String reason = safeReason(ex.getResponseBodyAsString());
		if (StringUtils.hasText(reason)) {
			return new BusinessException(ErrorCode.PAYMENT_FAILED, ErrorCode.PAYMENT_FAILED.getMessage(),
					Map.of("reason", reason));
		}
		return new BusinessException(ErrorCode.PAYMENT_FAILED);
	}

	private BusinessException mapCancelError(RestClientResponseException ex) {
		return new BusinessException(ErrorCode.PAYMENT_UPSTREAM_ERROR);
	}

	private void requireSecret() {
		if (!StringUtils.hasText(properties.secretKey())) {
			throw new BusinessException(ErrorCode.PAYMENT_UPSTREAM_ERROR);
		}
	}

	private String baseUrl() {
		return StringUtils.hasText(properties.baseUrl())
				? properties.baseUrl().replaceAll("/$", "")
				: "https://api.tosspayments.com";
	}

	private String authorizationHeader() {
		String token = Base64.getEncoder()
				.encodeToString((properties.secretKey() + ":").getBytes(StandardCharsets.UTF_8));
		return "Basic " + token;
	}

	private static String text(JsonNode node, String field) {
		if (node == null || node.isMissingNode() || node.isNull()) {
			return null;
		}
		JsonNode value = node.get(field);
		if (value == null || value.isNull()) {
			return null;
		}
		return value.asString();
	}

	private static long amount(JsonNode node) {
		if (node == null || node.isMissingNode() || node.isNull()) {
			return 0L;
		}
		JsonNode value = node.get("totalAmount");
		if (value == null || value.isNull()) {
			value = node.get("amount");
		}
		if (value == null || value.isNull() || !value.isNumber()) {
			return 0L;
		}
		return value.asLong();
	}

	/** 토스 메시지 중 사용자에게 안전한 짧은 문구만 남긴다. 키·내부 코드는 넣지 않는다. */
	private static String safeReason(String body) {
		if (!StringUtils.hasText(body) || body.length() > 200) {
			return null;
		}
		if (body.contains("billingKey") || body.contains("secret") || body.contains("authKey")) {
			return null;
		}
		return body.length() > 80 ? body.substring(0, 80) : body;
	}
}
