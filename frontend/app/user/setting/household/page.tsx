import type { Metadata } from "next";

import { SettingHouseholdContainer } from "./_components/SettingHouseholdContainer/SettingHouseholdContainer";

export const metadata: Metadata = {
  title: "가구원 설정",
  robots: { index: false },
};

/** p1.3.1 가구원 설정. live일 때 API 5·6을 붙인다 */
export default function SettingHouseholdPage() {
  return <SettingHouseholdContainer live />;
}
