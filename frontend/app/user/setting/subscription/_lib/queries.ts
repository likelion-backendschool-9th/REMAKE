// 구독(API 57~60). 구독 관리 화면(p1.3.4)과 토스 성공 복귀(billing-success)만 쓴다.
// 구독을 시작하면 users.plan이 PREMIUM이 되고 남은 생성 횟수가 구독 한도로 바뀌어 프로필·남은 횟수를 다시 받는다(SUB-04, SUB-21).

import { type QueryClient, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { api, createApiFetch, TIMEOUT_MS, unwrap } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";
import { profileKeys } from "@/lib/queries/profile";
import { usageQuotaKeys } from "@/lib/queries/usage-quotas";

import type { Subscription } from "./subscription";

type SubscriptionResponse = components["schemas"]["SubscriptionResponse"];
export type BillingAuth = components["schemas"]["BillingAuthResponse"];
export type StartSubscriptionRequest = components["schemas"]["StartSubscriptionRequest"];

export const subscriptionKeys = {
  all: ["subscription"] as const,
};

function toSubscription(data: SubscriptionResponse): Subscription {
  return {
    status: data.status,
    price: data.price,
    nextBillingDate: data.nextBillingDate ?? null,
    // 해지 예약(CANCELED)의 이용 종료일. 조회(API 57)·해지(API 60)·구독 시작 응답 모두 여기를 거친다
    currentPeriodEnd: data.currentPeriodEnd ?? null,
  };
}

/** 내 구독(API 57, GET /user/subscription). NONE이면 구독 전, ACTIVE·CANCELED면 구독 중 화면 */
export function useSubscriptionQuery(options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: subscriptionKeys.all,
    queryFn: async (): Promise<Subscription> =>
      toSubscription(unwrap(await api.GET("/api/v1/user/subscription"))),
    enabled: options?.enabled ?? true,
  });
}

/** 카드 등록 창 초기값(API 58, POST /user/subscription/billing-auth). customerKey로 토스 창을 연다 */
export function usePrepareBillingAuthMutation() {
  return useMutation({
    mutationFn: async (): Promise<BillingAuth> =>
      unwrap(await api.POST("/api/v1/user/subscription/billing-auth")),
  });
}

/**
 * 해지 예약(API 60, POST /user/subscription/cancel). 이미 해지 예약이면 그대로 200(멱등).
 * 응답이 API 57과 같은 모양이라 그대로 캐시에 넣는다. plan은 다음 결제일까지 PREMIUM이라 프로필은 두고 간다
 */
export function useCancelSubscriptionMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (): Promise<Subscription> =>
      toSubscription(unwrap(await api.POST("/api/v1/user/subscription/cancel"))),
    onSuccess: (subscription) => queryClient.setQueryData(subscriptionKeys.all, subscription),
  });
}

let inflight: { key: string; promise: Promise<Subscription> } | null = null;

/**
 * 구독 시작은 서버가 빌링키 발급과 첫 결제를 이어서 하므로 기본 30초보다 길게 기다린다. 화면이 먼저 시간 초과로 실패를 보이는데
 * 서버에서는 구독이 시작되는 어긋남을 줄인다(PR #708 리뷰). 길이는 AI 요청과 같은 값을 쓴다
 */
const subscribeFetch = createApiFetch(TIMEOUT_MS.ai);

/**
 * 구독 시작(API 59, POST /user/subscription): 서버가 authKey로 billingKey를 받고 첫 달을 결제한다.
 * 같은 authKey로 두 번 불려도(개발 모드의 effect 두 번 실행·다시 그리기) 요청은 한 번만 보낸다.
 * authKey는 한 번만 쓸 수 있고 결제를 자동으로 다시 보내면 안 된다(SUB-07 이중 결제 방지, SUB-09).
 * 실패해도 같은 약속을 돌려주므로 다시 시도하려면 카드 등록부터 새로 한다.
 */
export function startSubscription(body: StartSubscriptionRequest): Promise<Subscription> {
  const key = `${body.customerKey}:${body.authKey}`;
  if (inflight?.key === key) return inflight.promise;
  const promise = api
    .POST("/api/v1/user/subscription", { body, fetch: subscribeFetch })
    .then((result) => toSubscription(unwrap(result)));
  inflight = { key, promise };
  return promise;
}

/** 구독이 시작되면 화면 값은 응답으로 바꾸고, plan·남은 횟수가 바뀐 프로필·사용량은 다시 받는다 */
export function applyStartedSubscription(queryClient: QueryClient, subscription: Subscription) {
  queryClient.setQueryData(subscriptionKeys.all, subscription);
  void queryClient.invalidateQueries({ queryKey: profileKeys.all });
  void queryClient.invalidateQueries({ queryKey: usageQuotaKeys.all });
}
