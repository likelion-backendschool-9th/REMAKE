// 구독(API 57~60)의 쿼리 키와 응답 변환. 구독 관리 화면(p1.3.4)과 토스 성공 복귀(billing-success)가 같이 쓴다.
// 요청 함수와 쿼리 훅은 각 화면의 컴포넌트 폴더(api.ts·hook.ts)에 있다.

import type { components } from "@/api/schema";

import type { Subscription } from "../_lib/subscription";

type SubscriptionResponse = components["schemas"]["SubscriptionResponse"];
export type BillingAuth = components["schemas"]["BillingAuthResponse"];
export type StartSubscriptionRequest = components["schemas"]["StartSubscriptionRequest"];

export const subscriptionKeys = {
  all: ["subscription"] as const,
};

/** 서버 응답을 화면 값으로 바꾼다. 조회(API 57)·해지(API 60)·구독 시작(API 59) 응답 모두 여기를 거친다 */
export function toSubscription(data: SubscriptionResponse): Subscription {
  return {
    status: data.status,
    price: data.price,
    nextBillingDate: data.nextBillingDate ?? null,
    // 해지 예약(CANCELED)의 이용 종료일
    currentPeriodEnd: data.currentPeriodEnd ?? null,
  };
}
