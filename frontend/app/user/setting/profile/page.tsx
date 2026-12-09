import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { SettingContainer } from "./_components/SettingContainer/SettingContainer";

export const metadata: Metadata = {
  title: "계정",
  robots: { index: false },
};

/** p1.3 계정(예전 이름 설정). 값은 API 5, 레시피 수는 API 33, 토글은 API 6, 로그아웃은 API 3(live) */
export default function SettingProfilePage() {
  return (
    <PageTransition>
      <SettingContainer live />
    </PageTransition>
  );
}
