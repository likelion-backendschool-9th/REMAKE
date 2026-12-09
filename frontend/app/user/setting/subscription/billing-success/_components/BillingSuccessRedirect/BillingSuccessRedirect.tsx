"use client";

import { Spinner } from "@/components/Spinner/Spinner";

import { useStartSubscriptionOnReturn } from "./hook";

import styles from "./billingSuccessRedirect.module.css";

type BillingSuccessRedirectProps = {
  /** 토스가 붙여 준 카드 등록 인증 키. 한 번만 쓸 수 있다 */
  authKey?: string | null;
  /** API 58이 준 구매자 키(토스가 그대로 돌려준다) */
  customerKey?: string | null;
  /** true면 구독 시작 API를 부르고 이동한다. 값을 읽는 동안(Suspense)·미리보기는 false로 로딩만 보인다 */
  live?: boolean;
};

/**
 * 토스 카드 등록이 끝나 돌아온 주소(화면 없음, blueprint §4, #169). 구독 시작(API 59)을 기다리는 동안 가운데 로딩만 보인다.
 * 성공: 화면 값·프로필·남은 횟수를 바꾸고 구독 관리(구독 중 화면)로 간다.
 * 실패: 구독 관리로 돌아가 토스트. 첫 결제 거절(PAYMENT_FAILED)은 billing-fail과 같은 "결제 실패" 문구(#170),
 * 그 밖에는 errors.md 문구(BILLING_AUTH_FAILED·ALREADY_SUBSCRIBED·PAYMENT_UPSTREAM_ERROR 등).
 * 결제를 자동으로 다시 보내지 않는다(SUB-07). 뒤로 가기에 authKey 주소가 남지 않게 replace.
 */
export function BillingSuccessRedirect({
  authKey = null,
  customerKey = null,
  live = false,
}: BillingSuccessRedirectProps) {
  useStartSubscriptionOnReturn({ authKey, customerKey, live });

  return (
    <main className={styles.main} aria-busy="true">
      <Spinner size={48} label="구독을 시작하는 중" />
    </main>
  );
}
