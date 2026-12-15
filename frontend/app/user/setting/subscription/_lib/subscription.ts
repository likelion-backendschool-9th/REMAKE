// 구독 관리(p1.3.4) 화면 값과 문구. 서버 값은 ../_api/subscription.ts(쿼리 키·응답 변환)와 각 화면의 api.ts(API 57~60), 토스 카드 등록 창은 ./toss-billing.ts(#169).

import { getErrorMessageByCode } from "@/lib/error-messages";
import { showFlashToast } from "@/lib/flash-toast";

export const SUBSCRIPTION_PATH = "/user/setting/subscription";
/** 토스 카드 등록이 끝나면 돌아오는 주소(blueprint §4). requestBillingAuth의 successUrl. 여기서 API 59로 구독을 시작한다(#169) */
export const BILLING_SUCCESS_PATH = "/user/setting/subscription/billing-success";
/** 토스 카드 등록 창이 실패·취소하면 돌아오는 주소(blueprint §4). 토스 SDK requestBillingAuth의 failUrl로 쓴다(#169) */
export const BILLING_FAIL_PATH = "/user/setting/subscription/billing-fail";

/**
 * 결제 실패를 알리고 구독 관리로 돌아갈 때 부른다(#170 결정: 구독 결제 화면 + "결제 실패" 토스트).
 * 토스 창 실패·취소 복귀(billing-fail)와 첫 결제 실패(API 59 PAYMENT_FAILED, #169)가 같은 문구를 쓴다.
 * 옮겨 간 구독 관리 화면에서 /user 공통 FlashToastHost가 띄운다. 화면 이동 전에 부른다
 */
export function showPaymentFailedToast() {
  showFlashToast(getErrorMessageByCode("PAYMENT_FAILED"), "error", SUBSCRIPTION_PATH);
}

export type SubscriptionStatus = "NONE" | "ACTIVE" | "CANCELED";

export type Subscription = {
  status: SubscriptionStatus;
  /** 원 단위 정수 */
  price: number;
  /** "2026-12-22". 구독 전(NONE)이면 화면은 이 값 대신 "첫 결제일: 오늘 (결제 즉시)"를 보인다(피그마 12/9 개선안). 서버 스키마가 nullable이라 null이면 "-" */
  nextBillingDate: string | null;
  /**
   * 해지 예약(CANCELED)의 혜택 마지막 날(다음 결제일 전날, API 57). 화면 "이용 종료일". 그 밖의 상태는 null.
   * API 변환(toSubscription)에서 빠지지 않도록 필수 필드로 둔다
   */
  currentPeriodEnd: string | null;
};

/** 마크업 확인용 값(피그마 p1.3.4와 같음). 미리보기(app/dev)에서만 쓴다 */
export const SAMPLE_SUBSCRIPTION: Subscription = {
  status: "NONE",
  price: 9900,
  nextBillingDate: "2026-12-22",
  currentPeriodEnd: null,
};

/** 혜택 2개(피그마 p1.3.4 12/9 개선안: 그림 없이 제목 text/warning + 설명 한 줄) */
export const BENEFITS = [
  { title: "맞춤 레시피 추천 하루 4회", description: "하루 2회에서 4회로 더 많이 받아 보세요" },
  { title: "7일 식단표 월 4회", description: "월 1회(최대 5일)에서 매주 7일 치로 늘어나요" },
] as const;

/**
 * "구독 유의사항" 아코디언 목록(피그마 p1.3.4-구독하기-유의사항 펼침).
 * 결제 약관(docs/developer/payment-terms.md) 2·3·4·8·9조에서 사용자가 알아야 할 것만 짧게 옮겼다. 약관이 바뀌면 함께 고친다
 */
export const SUBSCRIPTION_NOTICES = [
  "구독하면 첫 달 요금이 바로 결제되고, 매달 같은 날 등록한 카드로 자동 결제돼요.",
  "자동 결제가 실패하면 구독이 바로 끝나요. 다시 구독하려면 카드를 새로 등록해야 해요.",
  "해지해도 다음 결제일 전날까지 혜택은 그대로이고, 그 뒤로는 결제되지 않아요.",
  "결제 후 7일 안에 프리미엄 혜택을 쓰지 않았다면 전액 환불받을 수 있어요. 그 밖에는 이미 결제한 기간을 환불하지 않아요.",
  "금액이나 혜택이 바뀌면 다음 결제일 30일 전에 미리 알려 드려요.",
  "지금은 시연용 결제라 실제 카드 대금이 청구되지 않아요.",
] as const;

// "자세히 보기" 약관 드로워의 결제 약관 본문(11/24 확정). 원문 docs/developer/payment-terms.md
export { PAYMENT_TERMS } from "@/lib/legal/payment-terms";
