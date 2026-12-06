package com.remake.subscription.application.port.out;

import java.util.Optional;

/**
 * 토스 자동결제: billingKey 발급·청구·주문 조회·결제 취소.
 * 시크릿·billingKey·paymentKey는 호출부·로그에 남기지 않는다.
 */
public interface TossBillingPort {

	IssuedBillingKey issueBillingKey(String authKey, String customerKey);

	ChargedPayment charge(String billingKey, String customerKey, String orderId, String orderName, long amount);

	/**
	 * orderId로 이미 승인된 결제를 찾는다. 청구 타임아웃·커밋 실패 뒤 중복 orderId를 복구할 때 쓴다.
	 *
	 * @return DONE이면 결제 정보, 404·비DONE이면 empty
	 * @throws com.remake.global.error.BusinessException 조회 자체 실패(5xx·네트워크·시크릿 등).
	 *         empty와 구분해야 하며, 호출부는 이 경우 구독을 종료하면 안 된다.
	 */
	Optional<ChargedPayment> findPaidByOrderId(String orderId);

	/** 결제 전액(또는 일부) 취소. 환불 요청(#343)에서 쓴다. */
	void cancelPayment(String paymentKey, String cancelReason, long cancelAmount);

	/** 전액 취소 가능한 결제의 키. 이미 같은 금액이 전액 취소됐으면 empty, 그 외 상태나 조회 실패는 예외. */
	Optional<String> findPaymentKeyForFullCancellation(String orderId, long expectedAmount);

	void cancelPayment(String paymentKey, String cancelReason, long cancelAmount, String idempotencyKey);

	record IssuedBillingKey(String billingKey) {
	}

	record ChargedPayment(String paymentKey, long amount) {
	}
}
