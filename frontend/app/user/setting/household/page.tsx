import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { SettingHouseholdContainer } from "./_components/SettingHouseholdContainer/SettingHouseholdContainer";

export const metadata: Metadata = {
  title: "가구원 설정",
  robots: { index: false },
};

/** p1.3.1 가구원 설정. API 6으로 저장한다(live) */
export default function SettingHouseholdPage() {
  return (
    <PageTransition>
      <SettingHouseholdContainer live />
    </PageTransition>
  );
}
