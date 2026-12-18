import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { DiscardedContainer } from "./_components/DiscardedContainer/DiscardedContainer";
import { DiscardedFromQuery } from "./_components/DiscardedFromQuery/DiscardedFromQuery";

export const metadata: Metadata = {
  title: "버린 식재료",
  robots: { index: false },
};

/** p3.4.1 이번 달 버린 식재료. ?month=는 브라우저에서 읽어(DiscardedFromQuery) 화면을 정적으로 둔다(불러오는 중 모양이 fallback) */
export default function DiscardedPage() {
  return (
    <PageTransition>
      <Suspense fallback={<DiscardedContainer live />}>
        <DiscardedFromQuery />
      </Suspense>
    </PageTransition>
  );
}
