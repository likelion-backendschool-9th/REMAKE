import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { EditIngredientContainer } from "./_components/EditIngredientContainer/EditIngredientContainer";
import { EditIngredientFromRoute } from "./_components/EditIngredientFromRoute/EditIngredientFromRoute";

export const metadata: Metadata = {
  title: "재료 수정",
  robots: { index: false },
};

/** p2.1 재료 수정. 주소 값은 브라우저에서 읽어(EditIngredientFromRoute) 화면을 정적 셸로 둔다(불러오는 중 모양이 fallback) */
export default function EditIngredientPage() {
  return (
    <PageTransition>
      <Suspense fallback={<EditIngredientContainer />}>
        <EditIngredientFromRoute />
      </Suspense>
    </PageTransition>
  );
}
