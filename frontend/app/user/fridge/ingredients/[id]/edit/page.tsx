import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { EditIngredientContainer } from "./_components/EditIngredientContainer/EditIngredientContainer";

export const metadata: Metadata = {
  title: "재료 수정",
  robots: { index: false },
};

/** p2.1 재료 수정. cacheComponents에서는 params를 Suspense 안에서 읽는다(불러오는 중 모양이 fallback) */
export default function EditIngredientPage({ params }: { params: Promise<{ id: string }> }) {
  return (
    <PageTransition>
      <Suspense fallback={<EditIngredientContainer />}>
        <EditIngredientContent params={params} />
      </Suspense>
    </PageTransition>
  );
}

async function EditIngredientContent({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  // 양의 정수가 아니면 잘못된 주소(null)로 보내 "재료를 찾을 수 없어요"를 보인다
  const ingredientId = /^[1-9]\d*$/.test(id) ? Number(id) : null;
  return (
    <EditIngredientContainer key={ingredientId ?? "invalid"} ingredientId={ingredientId} live />
  );
}
