import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { RecipeDetailContainer } from "./_components/RecipeDetailContainer/RecipeDetailContainer";
import { RecipeDetailFromRoute } from "./_components/RecipeDetailFromRoute/RecipeDetailFromRoute";

export const metadata: Metadata = {
  title: "레시피 상세",
  robots: { index: false },
};

/** p4.1.1 레시피 상세. 주소 값은 브라우저에서 읽어(RecipeDetailFromRoute) 화면을 정적 셸로 둔다(스켈레톤이 fallback) */
export default function RecipeDetailPage() {
  return (
    <PageTransition>
      <Suspense fallback={<RecipeDetailContainer />}>
        <RecipeDetailFromRoute />
      </Suspense>
    </PageTransition>
  );
}
