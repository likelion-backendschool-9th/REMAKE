import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { AddIngredientContainer } from "./_components/AddIngredientContainer/AddIngredientContainer";

export const metadata: Metadata = {
  title: "재료 추가",
  robots: { index: false },
};

/**
 * p2.2 재료 추가. 단위 조회(API 14)와 저장(API 15)은 live일 때 컨테이너가 서버로 한다.
 * 재료명을 먼저 써야 단위·수량이 정해지므로 재료명 시트를 연 채로 들어온다
 */
export default function AddIngredientPage() {
  return (
    <PageTransition>
      <AddIngredientContainer live initialSheet="name" />
    </PageTransition>
  );
}
