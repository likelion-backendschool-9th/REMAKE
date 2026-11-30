import { type ReactNode, Suspense } from "react";

import { FlashToastHost } from "./_components/FlashToastHost/FlashToastHost";
import { TestTaskReturnButton } from "./_components/TestTaskReturnButton/TestTaskReturnButton";

/**
 * /user 화면 공통.
 * - FlashToastHost: 앞 화면이 showFlashToast로 남긴 토스트를 옮겨 간 화면에 띄운다(lib/flash-toast.ts)
 * - TestTaskReturnButton: 1·2차 테스트 중에만 보이는 "과제 목록" 버튼(테스트가 끝나면 지운다, #379)
 */
export default function UserLayout({ children }: { children: ReactNode }) {
  return (
    <>
      {children}
      <Suspense fallback={null}>
        <FlashToastHost />
      </Suspense>
      <TestTaskReturnButton />
    </>
  );
}
