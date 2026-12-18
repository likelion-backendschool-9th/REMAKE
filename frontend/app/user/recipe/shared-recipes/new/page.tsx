import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { ShareRecipeContainer } from "./_components/ShareRecipeContainer/ShareRecipeContainer";
import { ShareRecipeFromQuery } from "./_components/ShareRecipeFromQuery/ShareRecipeFromQuery";

export const metadata: Metadata = {
  title: "레시피 공유하기",
  robots: { index: false },
};

/** 레시피 공유하기. ?recipeId=는 브라우저에서 읽어(ShareRecipeFromQuery) 화면을 정적으로 둔다 */
export default function ShareRecipePage() {
  return (
    <PageTransition>
      <Suspense fallback={<ShareRecipeContainer />}>
        <ShareRecipeFromQuery />
      </Suspense>
    </PageTransition>
  );
}
