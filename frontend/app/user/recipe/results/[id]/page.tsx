import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { RecipeResultContainer } from "./_components/RecipeResultContainer/RecipeResultContainer";
import { RecipeResultFromRoute } from "./_components/RecipeResultFromRoute/RecipeResultFromRoute";

export const metadata: Metadata = {
  title: "레시피 생성",
  robots: { index: false },
};

/** p4.1.3 레시피 생성 결과. 주소 값은 브라우저에서 읽어(RecipeResultFromRoute) 화면을 정적 셸로 둔다(불러오는 중 모양이 fallback) */
export default function RecipeResultPage() {
  return (
    <PageTransition>
      <Suspense fallback={<RecipeResultContainer />}>
        <RecipeResultFromRoute />
      </Suspense>
    </PageTransition>
  );
}
