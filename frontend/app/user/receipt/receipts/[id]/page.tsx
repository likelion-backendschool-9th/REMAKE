import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { ReceiptDetailContainer } from "./_components/ReceiptDetailContainer/ReceiptDetailContainer";

export const metadata: Metadata = {
  title: "영수증",
  robots: { index: false },
};

/** p3.2 영수증 디테일. cacheComponents에서는 params를 Suspense 안에서 읽는다(불러오는 중 모양이 fallback) */
export default function ReceiptDetailPage({ params }: { params: Promise<{ id: string }> }) {
  return (
    <PageTransition>
      <Suspense fallback={<ReceiptDetailContainer />}>
        <ReceiptDetailContent params={params} />
      </Suspense>
    </PageTransition>
  );
}

async function ReceiptDetailContent({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  // 양의 정수가 아니면 잘못된 주소(null)로 보내 "영수증을 찾을 수 없어요"를 보인다
  const receiptId = /^[1-9]\d*$/.test(id) ? Number(id) : null;
  return <ReceiptDetailContainer key={receiptId ?? "invalid"} receiptId={receiptId} live />;
}
