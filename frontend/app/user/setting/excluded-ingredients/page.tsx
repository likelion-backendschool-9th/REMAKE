import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { ExcludedIngredientsContainer } from "./_components/ExcludedIngredientsContainer/ExcludedIngredientsContainer";

export const metadata: Metadata = {
  title: "알레르기 재료 제외",
  robots: { index: false },
};

/** p1.3.2 알레르기 재료 제외. API 7로 받고 API 8로 저장한다(live) */
export default function SettingExcludedIngredientsPage() {
  return (
    <PageTransition>
      <ExcludedIngredientsContainer live />
    </PageTransition>
  );
}
