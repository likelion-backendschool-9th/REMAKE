"use client";

import { useEffect } from "react";

import { useQueryClient } from "@tanstack/react-query";

import { waitForRecipeSaveSettled } from "@/api/recipes";
import { Snackbar, SNACKBAR_VISIBLE_MS } from "@/components/Snackbar/Snackbar";
import { Toast } from "@/components/Toast/Toast";
import { useSaveRecipeMutation } from "@/hooks/recipes";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage } from "@/lib/error-messages";
import { trackErrorShown } from "@/lib/events";

import {
  markUnsavedRecipeNoticed,
  subscribeUnsavedRecipeNotice,
  takeUnsavedRecipeNotice,
  UNSAVED_RECIPE_LEAVE_MESSAGE,
} from "../../_lib/unsaved-recipe-notice";

import styles from "./unsavedRecipeSnackbar.module.css";

type SaveResultToast = { variant: "success" | "error"; message: string };

type UnsavedRecipeSnackbarProps = {
  /** 처음부터 띄울 레시피 id. 미리보기(app/dev)용 */
  initialRecipeId?: number | null;
  /** false면 "저장"을 눌러도 API를 부르지 않고 저장 토스트만 보인다(미리보기) */
  live?: boolean;
};

/**
 * /user 공통 레이아웃에 한 번 두는 "미저장 레시피는 3일 후 사라져요 / 저장" 스낵바(12/8 이준호 결정).
 * 저장하지 않은 생성 결과 화면(p4.1.3)을 떠나면(useUnsavedLeaveNotice) 도착한 화면 아래에 5초 동안 띄운다.
 * 저장·저장 취소 요청 중에 떠났으면 그 요청이 끝날 때까지 기다렸다가, 최종적으로 저장되지 않았을 때(저장 실패·취소 성공)만 띄운다.
 * 결과 화면은 떠나면서 사라지므로 요청이 끝난 뒤의 판단은 떠난 뒤에도 남아 있는 이 레이아웃이 한다(PR #687 리뷰).
 * "저장"을 누르면 그 자리에서 저장(API 34)하고 결과를 토스트로 알린다. 화면을 옮겨도 저장 요청이 끊기지 않도록
 * 저장도 레이아웃에 붙어 있는 이 컴포넌트가 부른다.
 */
export function UnsavedRecipeSnackbar({
  initialRecipeId = null,
  live = true,
}: UnsavedRecipeSnackbarProps) {
  const snackbar = useTimedToast<number>(initialRecipeId, SNACKBAR_VISIBLE_MS);
  const toast = useTimedToast<SaveResultToast>();
  const saveMutation = useSaveRecipeMutation();
  const queryClient = useQueryClient();
  const { show: showSnackbar } = snackbar;

  useEffect(() => {
    let active = true;
    const flush = () => {
      const recipeId = takeUnsavedRecipeNotice();
      if (recipeId === null) return;
      void waitForRecipeSaveSettled(queryClient, recipeId).then((saved) => {
        // 저장됐거나 상세 캐시가 없어 모르면 띄우지 않는다. /user를 벗어나 레이아웃이 사라졌어도 띄우지 않는다
        if (!active || saved !== false || !markUnsavedRecipeNoticed(recipeId)) return;
        showSnackbar(recipeId);
      });
    };
    flush();
    const unsubscribe = subscribeUnsavedRecipeNotice(flush);
    return () => {
      active = false;
      unsubscribe();
    };
  }, [queryClient, showSnackbar]);

  const handleSave = () => {
    const recipeId = snackbar.value;
    if (recipeId === null || saveMutation.isPending) return;
    snackbar.dismiss();
    if (!live) {
      toast.show({ variant: "success", message: "레시피를 저장했어요" });
      return;
    }
    // E44 recipe_saved는 SERVER 이벤트라 프론트에서 보내지 않는다
    saveMutation.mutate(
      { recipeId },
      {
        onSuccess: (data) => {
          toast.show({
            variant: "success",
            message:
              data.cartAddedCount > 0
                ? `저장하고 부족한 재료 ${data.cartAddedCount}개를 장바구니에 담았어요`
                : "레시피를 저장했어요",
          });
        },
        onError: (error) => {
          trackErrorShown(error);
          toast.show({ variant: "error", message: getErrorMessage(error) });
        },
      },
    );
  };

  return (
    <div className={styles.area} role="status" aria-live="polite">
      {snackbar.value !== null && (
        <Snackbar
          isLeaving={snackbar.isLeaving}
          onLeft={snackbar.remove}
          action={{ label: "저장", onClick: handleSave }}
        >
          {UNSAVED_RECIPE_LEAVE_MESSAGE}
        </Snackbar>
      )}
      {toast.value && (
        <Toast variant={toast.value.variant} isLeaving={toast.isLeaving} onLeft={toast.remove}>
          {toast.value.message}
        </Toast>
      )}
    </div>
  );
}
