import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { ReceiptDetailContainer } from "./_components/ReceiptDetailContainer/ReceiptDetailContainer";
import { ReceiptDetailFromRoute } from "./_components/ReceiptDetailFromRoute/ReceiptDetailFromRoute";

export const metadata: Metadata = {
  title: "영수증",
  robots: { index: false },
};

/** p3.2 영수증 디테일. 주소 값은 브라우저에서 읽어(ReceiptDetailFromRoute) 화면을 정적 셸로 둔다(불러오는 중 모양이 fallback) */
export default function ReceiptDetailPage() {
  return (
    <PageTransition>
      <Suspense fallback={<ReceiptDetailContainer />}>
        <ReceiptDetailFromRoute />
      </Suspense>
    </PageTransition>
  );
}
