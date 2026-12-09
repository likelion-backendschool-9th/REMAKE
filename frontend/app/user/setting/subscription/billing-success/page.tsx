import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { BillingSuccessRedirect } from "./_components/BillingSuccessRedirect/BillingSuccessRedirect";

export const metadata: Metadata = {
  title: "구독 관리",
  robots: { index: false },
};

type Search = string | string[] | undefined;

type Props = {
  searchParams: Promise<{ authKey?: Search; customerKey?: Search }>;
};

/**
 * 토스 카드 등록이 끝나면 돌아오는 주소(화면 없음, blueprint §4, #169).
 * 토스가 붙여 준 authKey·customerKey로 구독을 시작(API 59)하고 구독 관리로 간다.
 * cacheComponents에서는 searchParams를 Suspense 안에서 읽는다.
 */
export default function BillingSuccessPage(props: Props) {
  return (
    <PageTransition>
      <Suspense fallback={<BillingSuccessRedirect />}>
        <Content {...props} />
      </Suspense>
    </PageTransition>
  );
}

function first(value: Search): string | null {
  const raw = Array.isArray(value) ? value[0] : value;
  return raw ? raw : null;
}

async function Content({ searchParams }: Props) {
  const search = await searchParams;
  return (
    <BillingSuccessRedirect
      authKey={first(search.authKey)}
      customerKey={first(search.customerKey)}
      live
    />
  );
}
