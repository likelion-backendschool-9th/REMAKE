import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { SharedRecipeDetailContainer } from "./_components/SharedRecipeDetailContainer/SharedRecipeDetailContainer";
import { SharedRecipeDetailFromRoute } from "./_components/SharedRecipeDetailFromRoute/SharedRecipeDetailFromRoute";

export const metadata: Metadata = {
  title: "공유 레시피",
  robots: { index: false },
};

/** 공유 레시피 상세. 주소 값은 브라우저에서 읽어(SharedRecipeDetailFromRoute) 화면을 정적 셸로 둔다 */
export default function SharedRecipeDetailPage() {
  return (
    <PageTransition>
      <Suspense fallback={<SharedRecipeDetailContainer />}>
        <SharedRecipeDetailFromRoute />
      </Suspense>
    </PageTransition>
  );
}
