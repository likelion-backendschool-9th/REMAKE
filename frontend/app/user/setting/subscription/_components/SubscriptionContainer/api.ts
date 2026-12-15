import { api, unwrap } from "@/api/client";

import { type BillingAuth, toSubscription } from "../../_api/subscription";
import type { Subscription } from "../../_lib/subscription";

// 구독 관리 화면(p1.3.4)만 보내는 요청

/** 내 구독(API 57, GET /user/subscription). NONE이면 구독 전, ACTIVE·CANCELED면 구독 중 화면 */
export async function fetchSubscription(): Promise<Subscription> {
  return toSubscription(unwrap(await api.GET("/api/v1/user/subscription")));
}

/** 카드 등록 창 초기값(API 58, POST /user/subscription/billing-auth). customerKey로 토스 창을 연다 */
export async function prepareBillingAuth(): Promise<BillingAuth> {
  return unwrap(await api.POST("/api/v1/user/subscription/billing-auth"));
}

/** 해지 예약(API 60, POST /user/subscription/cancel). 이미 해지 예약이면 그대로 200(멱등) */
export async function cancelSubscription(): Promise<Subscription> {
  return toSubscription(unwrap(await api.POST("/api/v1/user/subscription/cancel")));
}
