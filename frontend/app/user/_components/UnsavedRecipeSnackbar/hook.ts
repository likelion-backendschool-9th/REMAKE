import { useEffect } from "react";

import { useQueryClient } from "@tanstack/react-query";

import { waitForRecipeSaveSettled } from "@/api/recipes";
import { SNACKBAR_VISIBLE_MS } from "@/components/Snackbar/Snackbar";
import { useSaveRecipeMutation } from "@/hooks/recipes";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage } from "@/lib/error-messages";
import { trackErrorShown } from "@/lib/events";

import {
  markUnsavedRecipeNoticed,
  subscribeUnsavedRecipeNotice,
  takeUnsavedRecipeNotice,
} from "../../_lib/unsaved-recipe-notice";

type SaveResultToast = { variant: "success" | "error"; message: string };

export type UnsavedRecipeSnackbarOptions = {
  /** 처음부터 띄울 레시피 id. 미리보기(app/dev)용 */
  initialRecipeId?: number | null;
  /** false면 "저장"을 눌러도 API를 부르지 않고 저장 토스트만 보인다(미리보기) */
  live?: boolean;
};

/**
 * 결과 화면을 떠나며 남긴 신호를 받아, 저장·저장 취소 요청이 끝난 뒤에도 저장되지 않았으면 스낵바를 띄우고,
 * 스낵바의 "저장"으로 그 자리에서 저장(API 34)한 결과를 토스트로 알린다
 */
export function useUnsavedRecipeSnackbar({
  initialRecipeId = null,
  live = true,
}: UnsavedRecipeSnackbarOptions) {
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

  return { snackbar, toast, handleSave };
}
