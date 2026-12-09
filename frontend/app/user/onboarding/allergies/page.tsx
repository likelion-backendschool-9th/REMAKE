import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { AllergiesContainer } from "./_components/AllergiesContainer/AllergiesContainer";

export const metadata: Metadata = {
  title: "제외할 재료 선택",
  robots: { index: false },
};

/** p1.2 알레르기 선택(온보딩). 완료하면 API 4로 두 단계 값을 저장한다(live) */
export default function OnboardingAllergiesPage() {
  return (
    <PageTransition>
      <AllergiesContainer live />
    </PageTransition>
  );
}
