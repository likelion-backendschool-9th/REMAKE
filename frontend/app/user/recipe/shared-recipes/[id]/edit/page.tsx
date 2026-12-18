import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { EditSharedRecipeContainer } from "./_components/EditSharedRecipeContainer/EditSharedRecipeContainer";
import { EditSharedRecipeFromRoute } from "./_components/EditSharedRecipeFromRoute/EditSharedRecipeFromRoute";

export const metadata: Metadata = {
  title: "레시피 수정하기",
  robots: { index: false },
};

/** 공유 레시피 수정하기. 주소 값은 브라우저에서 읽어(EditSharedRecipeFromRoute) 화면을 정적 셸로 둔다 */
export default function EditSharedRecipePage() {
  return (
    <PageTransition>
      <Suspense fallback={<EditSharedRecipeContainer />}>
        <EditSharedRecipeFromRoute />
      </Suspense>
    </PageTransition>
  );
}
