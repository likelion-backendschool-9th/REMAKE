import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { DiscardedContainer } from "./_components/DiscardedContainer/DiscardedContainer";

export const metadata: Metadata = {
  title: "버린 식재료",
  robots: { index: false },
};

type DiscardedPageProps = { searchParams: Promise<{ month?: string | string[] }> };

/** p3.4.1 이번 달 버린 식재료. cacheComponents에서는 searchParams를 Suspense 안에서 읽는다(불러오는 중 모양이 fallback) */
export default function DiscardedPage({ searchParams }: DiscardedPageProps) {
  return (
    <PageTransition>
      <Suspense fallback={<DiscardedContainer live />}>
        <DiscardedContent searchParams={searchParams} />
      </Suspense>
    </PageTransition>
  );
}

async function DiscardedContent({ searchParams }: DiscardedPageProps) {
  const { month } = await searchParams;
  // 형식이 틀린 값은 화면에서 이번 달로 본다(범위는 오늘 날짜가 필요해 화면에서 확인)
  return <DiscardedContainer live month={typeof month === "string" ? month : undefined} />;
}
