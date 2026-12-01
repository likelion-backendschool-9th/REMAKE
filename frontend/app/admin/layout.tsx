import { Suspense } from "react";

import { AdminGate } from "./_components/AdminGate/AdminGate";

/**
 * 모든 /admin 화면의 공통 틀. ADMIN 프로필만 사이드 메뉴와 본문을 본다.
 * 메뉴가 주소(usePathname)를 읽으므로 Suspense로 감싼다.
 */
export default function AdminRootLayout({ children }: LayoutProps<"/admin">) {
  return (
    <Suspense>
      <AdminGate>{children}</AdminGate>
    </Suspense>
  );
}
