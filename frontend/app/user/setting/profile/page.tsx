import type { Metadata } from "next";

import { SettingContainer } from "./_components/SettingContainer/SettingContainer";

export const metadata: Metadata = {
  title: "설정",
  robots: { index: false },
};

/** p1.3 설정. 프로필·토글·로그아웃은 live일 때 API 5·6·3을 붙인다 */
export default function SettingProfilePage() {
  return <SettingContainer live />;
}
