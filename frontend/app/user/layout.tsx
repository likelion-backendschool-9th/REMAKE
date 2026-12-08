import { type ReactNode, Suspense } from "react";

import { CoachMarkHost } from "./_components/CoachMarkHost/CoachMarkHost";
import { FlashToastHost } from "./_components/FlashToastHost/FlashToastHost";
import { MealPlanWatchHost } from "./_components/MealPlanWatchHost/MealPlanWatchHost";
import { QuickActionFab } from "./_components/QuickActionFab/QuickActionFab";
import { TestFloatingTools } from "./_components/TestFloatingTools/TestFloatingTools";
import { TestRatingPrompt } from "./_components/TestRatingPrompt/TestRatingPrompt";
import { TestSessionCleanup } from "./_components/TestSessionCleanup/TestSessionCleanup";
import { TestTaskToast } from "./_components/TestTaskToast/TestTaskToast";
import { UnsavedRecipeSnackbar } from "./_components/UnsavedRecipeSnackbar/UnsavedRecipeSnackbar";

/**
 * /user 화면 공통.
 * - FlashToastHost: showFlashToast로 남긴 토스트를 띄운다(화면 이동·식단표 결과 등, lib/flash-toast.ts)
 * - UnsavedRecipeSnackbar: 저장하지 않은 생성 결과 화면을 떠나면 "미저장 레시피는 3일 후 삭제돼요 / 저장" 스낵바
 * - MealPlanWatchHost: 식단표 생성 감시·결과 토스트·식단표/횟수 갱신(#480)
 * - QuickActionFab: 상단 탭 화면 오른쪽 아래 "빠른 사용"(레시피·커스텀·식단표·영수증 바로 가기, 1차 테스트 후기)
 * - TestFloatingTools: 1·2차 테스트 중에만 왼쪽 아래에 보이는 "버그 신고"·"과제 리스트" 버튼(테스트가 끝나면 지운다, #379)
 * - TestTaskToast: 자동 체크로 과제가 새로 완료될 때 위쪽에 잠깐 뜨는 과제별 완료 토스트(#480, 테스트가 끝나면 지운다)
 * - TestRatingPrompt: 자동 체크로 과제 3개를 다 끝냈을 때 위쪽에 뜨는 "평가 하기" 토스트(#472, 테스트가 끝나면 지운다)
 * - TestSessionCleanup: 테스트 표시가 남은 브라우저를 일반 계정으로 쓰면 표시를 지운다(#577, 테스트가 끝나면 지운다)
 * - CoachMarkHost: 온보딩을 마친 직후 냉장고에 도착하면 사용 가이드(코치 마크)를 한 번 띄운다(lib/coach-mark.ts)
 */
export default function UserLayout({ children }: { children: ReactNode }) {
  return (
    <>
      {children}
      <MealPlanWatchHost />
      {/* usePathname(주소 값)을 읽으므로 주소에 값이 든 화면에서도 미리 그리기가 되도록 Suspense 안에 둔다 */}
      <Suspense fallback={null}>
        <QuickActionFab />
      </Suspense>
      <Suspense fallback={null}>
        <FlashToastHost />
      </Suspense>
      <UnsavedRecipeSnackbar />
      <TestFloatingTools />
      <TestTaskToast />
      <TestRatingPrompt />
      <TestSessionCleanup />
      <Suspense fallback={null}>
        <CoachMarkHost />
      </Suspense>
    </>
  );
}
