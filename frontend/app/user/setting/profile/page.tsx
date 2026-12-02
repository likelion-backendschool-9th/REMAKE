import type { Metadata } from "next";

import { SettingContainer } from "./_components/SettingContainer/SettingContainer";

export const metadata: Metadata = {
  title: "설정",
  robots: { index: false },
};

/** p1.3 설정. 값은 API 5, 토글은 API 6, 로그아웃은 API 3(live) */
export default function SettingProfilePage() {
  return <SettingContainer live />;
}
