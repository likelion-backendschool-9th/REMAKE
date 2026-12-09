import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { HouseholdContainer } from "./_components/HouseholdContainer/HouseholdContainer";

export const metadata: Metadata = {
  title: "가구원 수",
  robots: { index: false },
};

/** p1.1 가구원 수(온보딩). 입력값은 2단계까지 보관한다(live) */
export default function OnboardingHouseholdPage() {
  return (
    <PageTransition>
      <HouseholdContainer live />
    </PageTransition>
  );
}
