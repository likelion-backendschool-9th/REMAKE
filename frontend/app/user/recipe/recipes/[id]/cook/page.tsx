import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { CookContainer } from "./_components/CookContainer/CookContainer";
import { CookFromRoute } from "./_components/CookFromRoute/CookFromRoute";

export const metadata: Metadata = {
  title: "재료 차감",
  robots: { index: false },
};

/** p4.1.1.2 레시피 사용 후 재료 차감. 주소 값은 브라우저에서 읽어(CookFromRoute) 화면을 정적 셸로 둔다(스켈레톤이 fallback) */
export default function CookPage() {
  return (
    <PageTransition>
      <Suspense fallback={<CookContainer />}>
        <CookFromRoute />
      </Suspense>
    </PageTransition>
  );
}
