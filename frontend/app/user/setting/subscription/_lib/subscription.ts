// 구독 관리(p1.3.4) 화면 값과 문구. 서버 값은 ./queries.ts(API 57~60), 토스 카드 등록 창은 ./toss-billing.ts(#169).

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
  /** "2026-12-22". 구독 전(NONE)이면 화면은 이 값 대신 "결제하지 않았어요"를 보인다(피그마 12/8). 서버 스키마가 nullable이라 null이면 "-" */
  nextBillingDate: string | null;
};

/** 마크업 확인용 값(피그마 p1.3.4와 같음). 미리보기(app/dev)에서만 쓴다 */
export const SAMPLE_SUBSCRIPTION: Subscription = {
  status: "NONE",
  price: 9900,
  nextBillingDate: "2026-12-22",
};

/**
 * 혜택 2개(피그마 p1.3.4 문구, 말투만 '요'로). 그림은 둘 다 50×50(피그마 12/8 새 그림, 구독하기·구독 해지 같은 그림).
 * 예전 그림과 같은 파일 이름을 쓰면 이미지 캐시에 남은 예전 그림이 보여서 이름을 바꿨다
 */
export const BENEFITS = [
  {
    image: "/images/subscription/benefit-recipe-card.png",
    label: "혜택 1.",
    name: "프리미엄",
    highlight: "PLUS",
    description:
      "하루 2회만 가능했던 나만의 맞춤 레시피 추천,\n이제 하루 최대 4회까지 더 풍성하게 받아볼 수 있어요",
  },
  {
    image: "/images/subscription/benefit-meal-calendar.png",
    label: "혜택 2.",
    name: "맥스",
    highlight: "MENUS",
    description:
      "월 1회(최대 5일) 제공되던 식단 관리에서 벗어나,\n매주 7일 치 맞춤 식단표를 월 4회까지 자유롭게 생성할 수 있어요",
  },
] as const;

// "자세히 보기" 약관 드로워의 결제 약관 본문(11/24 확정). 원문 docs/developer/payment-terms.md
export { PAYMENT_TERMS } from "@/lib/legal/payment-terms";
