import { api, createApiFetch, TIMEOUT_MS, unwrap } from "@/api/client";

import { type StartSubscriptionRequest, toSubscription } from "../../../_api/subscription";
import type { Subscription } from "../../../_lib/subscription";

// 토스 성공 복귀(billing-success)만 보내는 요청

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
