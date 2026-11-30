import type { Metadata } from "next";

import { AddIngredientContainer } from "./_components/AddIngredientContainer/AddIngredientContainer";

export const metadata: Metadata = {
  title: "재료 추가",
  robots: { index: false },
};

/** p2.2 재료 추가. 단위 조회(API 14)와 저장(API 15)은 live일 때 컨테이너가 서버로 한다 */
export default function AddIngredientPage() {
  return <AddIngredientContainer live />;
}
