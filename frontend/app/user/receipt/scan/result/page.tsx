import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { ReceiptScanResultContainer } from "./_components/ReceiptScanResultContainer/ReceiptScanResultContainer";

export const metadata: Metadata = {
  title: "영수증 재료",
  robots: { index: false },
};

/** p3.3 OCR 결과. 선택한 사진으로 분석을 시작하고 응답을 스캔 상태에 유지한다. */
export default function ReceiptResultPage() {
  return (
    <PageTransition>
      <ReceiptScanResultContainer />
    </PageTransition>
  );
}
