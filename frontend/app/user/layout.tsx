import { type ReactNode, Suspense } from "react";

import { BugReportButton } from "./_components/BugReportButton/BugReportButton";
import { FlashToastHost } from "./_components/FlashToastHost/FlashToastHost";
import { TestRatingPrompt } from "./_components/TestRatingPrompt/TestRatingPrompt";
import { TestTaskReturnButton } from "./_components/TestTaskReturnButton/TestTaskReturnButton";

/**
 * /user 화면 공통.
 * - FlashToastHost: 앞 화면이 showFlashToast로 남긴 토스트를 옮겨 간 화면에 띄운다(lib/flash-toast.ts)
 * - TestTaskReturnButton: 1·2차 테스트 중에만 보이는 "과제 목록" 버튼(테스트가 끝나면 지운다, #379)
 * - TestRatingPrompt: 자동 체크로 과제 3개를 다 끝냈을 때 위쪽에 뜨는 "평가 하기" 토스트(#472, 테스트가 끝나면 지운다)
 * - BugReportButton: 이 탭에서 /test를 연 뒤에만 보이는 오른쪽 아래 "버그 신고"
 */
export default function UserLayout({ children }: { children: ReactNode }) {
  return (
    <>
      {children}
      <Suspense fallback={null}>
        <FlashToastHost />
      </Suspense>
      <TestTaskReturnButton />
      <BugReportButton />
      <TestRatingPrompt />
    </>
  );
}
