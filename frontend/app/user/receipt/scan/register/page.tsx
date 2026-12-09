import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { ReceiptRegisterContainer } from "./_components/ReceiptRegisterContainer/ReceiptRegisterContainer";

export const metadata: Metadata = {
  title: "영수증 등록하기",
  robots: { index: false },
};

/** 테스트 영수증 등록하기(피그마 테스트 페이지). "첨부하기"로 고른 사진을 확인하고 스캔 결과로 넘어간다. */
export default function ReceiptRegisterPage() {
  return (
    <PageTransition>
      <ReceiptRegisterContainer />
    </PageTransition>
  );
}
