import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { BillingFailRedirect } from "./_components/BillingFailRedirect/BillingFailRedirect";

export const metadata: Metadata = {
  title: "구독 관리",
  robots: { index: false },
};

/** 토스 카드 등록 실패·취소 복귀(화면 없음). "결제 실패" 토스트를 남기고 구독 관리로 간다(#170, #327) */
export default function BillingFailPage() {
  return (
    <PageTransition>
      <BillingFailRedirect live />
    </PageTransition>
  );
}
