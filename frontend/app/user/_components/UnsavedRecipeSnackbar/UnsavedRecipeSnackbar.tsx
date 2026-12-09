"use client";

import { Snackbar } from "@/components/Snackbar/Snackbar";
import { Toast } from "@/components/Toast/Toast";

import { UNSAVED_RECIPE_LEAVE_MESSAGE } from "../../_lib/unsaved-recipe-notice";
import { type UnsavedRecipeSnackbarOptions, useUnsavedRecipeSnackbar } from "./hook";

import styles from "./unsavedRecipeSnackbar.module.css";

/**
 * /user 공통 레이아웃에 한 번 두는 "미저장 레시피는 3일 후 사라져요 / 저장" 스낵바(12/8 이준호 결정).
 * 저장하지 않은 생성 결과 화면(p4.1.3)을 떠나면(useUnsavedLeaveNotice) 도착한 화면 아래에 5초 동안 띄운다.
 * 저장·저장 취소 요청 중에 떠났으면 그 요청이 끝날 때까지 기다렸다가, 최종적으로 저장되지 않았을 때(저장 실패·취소 성공)만 띄운다.
 * 결과 화면은 떠나면서 사라지므로 요청이 끝난 뒤의 판단은 떠난 뒤에도 남아 있는 이 레이아웃이 한다(PR #687 리뷰).
 * "저장"을 누르면 그 자리에서 저장(API 34)하고 결과를 토스트로 알린다. 화면을 옮겨도 저장 요청이 끊기지 않도록
 * 저장도 레이아웃에 붙어 있는 이 컴포넌트가 부른다.
 */
export function UnsavedRecipeSnackbar(options: UnsavedRecipeSnackbarOptions) {
  const { snackbar, toast, handleSave } = useUnsavedRecipeSnackbar(options);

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
