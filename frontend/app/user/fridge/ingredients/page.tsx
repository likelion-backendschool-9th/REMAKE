import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { FridgeContainer } from "./_components/FridgeContainer/FridgeContainer";

export const metadata: Metadata = {
  title: "냉장고",
  robots: { index: false },
};

/** p2 냉장고(메인). 재료 목록(API 12)·요약(API 11)은 live일 때 컨테이너가 직접 불러온다 */
export default function FridgeIngredientsPage() {
  return (
    <PageTransition>
      <FridgeContainer live />
    </PageTransition>
  );
}
