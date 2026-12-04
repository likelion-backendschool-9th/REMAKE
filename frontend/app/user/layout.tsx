import { type ReactNode, Suspense } from "react";

import { FlashToastHost } from "./_components/FlashToastHost/FlashToastHost";
import { TestFloatingTools } from "./_components/TestFloatingTools/TestFloatingTools";
import { TestRatingPrompt } from "./_components/TestRatingPrompt/TestRatingPrompt";
import { TestSessionCleanup } from "./_components/TestSessionCleanup/TestSessionCleanup";
import { TestTaskToast } from "./_components/TestTaskToast/TestTaskToast";

/**
 * /user 화면 공통.
 * - FlashToastHost: 앞 화면이 showFlashToast로 남긴 토스트를 옮겨 간 화면에 띄운다(lib/flash-toast.ts)
 * - TestFloatingTools: 1·2차 테스트 중에만 왼쪽 아래에 보이는 "버그 신고"·"과제 리스트" 버튼(테스트가 끝나면 지운다, #379)
 * - TestTaskToast: 자동 체크로 과제가 새로 완료될 때 위쪽에 잠깐 뜨는 과제별 완료 토스트(#480, 테스트가 끝나면 지운다)
 * - TestRatingPrompt: 자동 체크로 과제 3개를 다 끝냈을 때 위쪽에 뜨는 "평가 하기" 토스트(#472, 테스트가 끝나면 지운다)
 * - TestSessionCleanup: 테스트 표시가 남은 브라우저를 일반 계정으로 쓰면 표시를 지운다(#577, 테스트가 끝나면 지운다)
 */
export default function UserLayout({ children }: { children: ReactNode }) {
  return (
    <>
      {children}
      <Suspense fallback={null}>
        <FlashToastHost />
      </Suspense>
      <TestFloatingTools />
      <TestTaskToast />
      <TestRatingPrompt />
      <TestSessionCleanup />
    </>
  );
}
