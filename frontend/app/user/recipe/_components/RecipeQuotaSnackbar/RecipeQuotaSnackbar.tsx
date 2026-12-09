"use client";

import { useRouter } from "next/navigation";

import { Snackbar } from "@/components/Snackbar/Snackbar";
import type { useTimedToast } from "@/hooks/useTimedToast";
import { pushForward } from "@/lib/nav-transition";
import { SUBSCRIPTION_HREF } from "@/lib/navigation";

import { RECIPE_QUOTA_EXHAUSTED_SNACKBAR } from "../../../_lib/recipe-generation";

type RecipeQuotaSnackbarProps = {
  /** useTimedToast<true>(null, SNACKBAR_VISIBLE_MS)의 반환값 */
  snackbar: ReturnType<typeof useTimedToast<true>>;
  /** 프리미엄은 더 올릴 구독이 없어 "확인"(닫기), 기본 회원은 "구독하기"(구독 화면) */
  isPremium: boolean;
  /** 화면마다 다른 위치(position: fixed 영역) */
  className: string;
};

/**
 * 오늘 레시피 생성 횟수를 다 썼을 때의 스낵바(피그마 p4.1-레시피-생성 횟수 소진 6316:5339, #322).
 * 레시피 홈 카드를 눌렀을 때와 생성·다시 받기로 마지막 횟수를 쓴 결과 화면이 같이 쓴다.
 * 문구를 바꿔 끼우면 읽히도록 영역은 항상 그려 둔다(blueprint §6.3)
 */
export function RecipeQuotaSnackbar({ snackbar, isPremium, className }: RecipeQuotaSnackbarProps) {
  const router = useRouter();
  return (
    <div className={className} role="status" aria-live="polite">
      {snackbar.value && (
        <Snackbar
          isLeaving={snackbar.isLeaving}
          onLeft={snackbar.remove}
          action={
            isPremium
              ? { label: "확인", onClick: snackbar.dismiss }
              : {
                  label: "구독하기",
                  onClick: () => {
                    snackbar.dismiss();
                    pushForward(router, SUBSCRIPTION_HREF);
                  },
                }
          }
        >
          {RECIPE_QUOTA_EXHAUSTED_SNACKBAR}
        </Snackbar>
      )}
    </div>
  );
}
