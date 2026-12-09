// 토스 카드 등록 창(자동결제 빌링 인증, #169).
// 프론트는 클라이언트 키로 창만 연다. billingKey 발급과 결제는 백엔드가 시크릿 키로 한다(API 59, blueprint §10).

import { env } from "@/lib/env";

import { BILLING_FAIL_PATH, BILLING_SUCCESS_PATH } from "./subscription";

/** 카드 등록 창을 열 수 없는 설정(키 없음·라이브 키). 화면은 PAYMENT_UPSTREAM_ERROR 문구로 알린다 */
export class TossBillingUnavailableError extends Error {
  constructor() {
    super("토스 클라이언트 키가 없거나 테스트 키가 아니에요");
    this.name = "TossBillingUnavailableError";
  }
}

/**
 * 토스 카드 등록 창을 연다(SDK requestBillingAuth).
 * 등록이 끝나면 토스가 BILLING_SUCCESS_PATH?customerKey=…&authKey=…로, 실패·취소면 BILLING_FAIL_PATH?code=…&message=…로 이동시킨다.
 * PC에서 창을 닫으면 이동 없이 reject된다(UserCancelError). 이때도 화면은 billing-fail과 같은 "결제 실패" 토스트를 쓴다(#170).
 *
 * - 클라이언트 키가 test_로 시작하지 않으면 열지 않는다. 시연은 테스트 키만 쓴다(결제 약관 8항, #170).
 * - 키가 비어 있으면 개발 모드에서만 토스 창 없이 가짜 authKey를 붙인 성공 주소를 돌려준다.
 *   백엔드가 TOSS_MOCK_ENABLED=true(로컬 기본값)여야 구독이 시작된다. 운영 빌드에서는 열지 않는다.
 *
 * @returns 화면이 직접 이동할 주소(개발 모드 가짜 등록). 토스 창을 열었으면 토스가 이동시키므로 undefined
 */
export async function openBillingAuth(customerKey: string): Promise<string | undefined> {
  const clientKey = env.tossClientKey;
  if (!clientKey) {
    if (env.isDev) return mockSuccessPath(customerKey);
    throw new TossBillingUnavailableError();
  }
  if (!clientKey.startsWith("test_")) throw new TossBillingUnavailableError();

  // SDK는 카드 등록을 누를 때만 받는다(구독 관리 화면 첫 로드에 넣지 않음)
  const { loadTossPayments } = await import("@tosspayments/tosspayments-sdk");
  const toss = await loadTossPayments(clientKey);
  await toss.payment({ customerKey }).requestBillingAuth({
    method: "CARD",
    successUrl: absoluteUrl(BILLING_SUCCESS_PATH),
    failUrl: absoluteUrl(BILLING_FAIL_PATH),
  });
  return undefined;
}

function absoluteUrl(path: string): string {
  return new URL(path, window.location.origin).toString();
}

function mockSuccessPath(customerKey: string): string {
  const search = new URLSearchParams({
    customerKey,
    authKey: `mock_auth_${crypto.randomUUID()}`,
  });
  return `${BILLING_SUCCESS_PATH}?${search.toString()}`;
}
