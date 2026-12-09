"use client";

import { useEffect } from "react";
import { useRouter } from "next/navigation";

import { Spinner } from "@/components/Spinner/Spinner";
import { replaceBack } from "@/lib/nav-transition";

import { showPaymentFailedToast, SUBSCRIPTION_PATH } from "../../../_lib/subscription";

import styles from "./BillingFailRedirect.module.css";

type BillingFailRedirectProps = {
  /** true면 토스트를 남기고 구독 관리로 바꿔 간다. 미리보기는 끈다 */
  live?: boolean;
};

/**
 * 토스 카드 등록 창이 실패·취소하면 돌아오는 주소(화면 없음, blueprint §4).
 * "결제 실패" 토스트를 남기고 구독 관리(p1.3.4)로 바꿔 간다(#170 결정). 뒤로 가기에 남지 않게 replace.
 * 토스가 붙여 주는 code·message는 쓰지 않고 에러 정의서의 PAYMENT_FAILED 문구로 알린다. 구독은 시작하지 않는다.
 */
export function BillingFailRedirect({ live = false }: BillingFailRedirectProps) {
  const router = useRouter();

  useEffect(() => {
    if (!live) return;
    showPaymentFailedToast();
    replaceBack(router, SUBSCRIPTION_PATH);
  }, [live, router]);

  return (
    <main className={styles.main} aria-busy="true">
      <Spinner size={48} label="구독 관리로 돌아가는 중" />
    </main>
  );
}
