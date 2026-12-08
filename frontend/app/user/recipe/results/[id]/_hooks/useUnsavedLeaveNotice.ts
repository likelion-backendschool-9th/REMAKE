"use client";

import { useEffect, useRef } from "react";

import { requestUnsavedRecipeNotice } from "../../../../_lib/unsaved-recipe-notice";
import { recipePath } from "../../../_lib/recipe";

/** 다시 받기로 옮겨 가는 새 결과 화면 주소의 앞부분(recipeResultPath) */
const RESULT_PATH_PREFIX = "/user/recipe/results/";

/**
 * 저장하지 않은 레시피의 생성 결과 화면(p4.1.3)을 떠나면, 도착한 화면에
 * "미저장 레시피는 3일 후 삭제돼요 / 저장" 스낵바(UnsavedRecipeSnackbar)를 띄우게 남긴다. 같은 레시피는 한 번만.
 * ← 버튼·휴대폰 뒤로 가기·탭 이동 등 어떻게 떠나든 화면이 정리될 때(사라지거나 숨겨질 때) 확인한다.
 * 요리 완료(…/cook)와 다시 받기(새 결과 화면)는 저장 확인을 따로 하므로 빼고, /user 밖(로그인 등)으로 가도 띄우지 않는다.
 * 개발 모드(StrictMode)는 처음 그릴 때 정리·재실행을 한 번 더 하므로, 정리할 때 바로 남기지 않고 다음 틱에 확인한다
 * (그 사이 다시 붙으면 취소). 그때는 주소도 도착한 화면으로 바뀌어 있다.
 *
 * @param recipeId 결과 화면의 레시피 id. 불러오기 전·미리보기는 undefined
 * @param saved 저장했거나 저장 요청 중이면 true
 */
export function useUnsavedLeaveNotice(recipeId: number | undefined, saved: boolean) {
  const latestRef = useRef({ recipeId, saved });
  const timerRef = useRef<number | null>(null);

  useEffect(() => {
    latestRef.current = { recipeId, saved };
  });

  useEffect(() => {
    if (timerRef.current !== null) {
      window.clearTimeout(timerRef.current);
      timerRef.current = null;
    }
    return () => {
      timerRef.current = window.setTimeout(() => {
        timerRef.current = null;
        const { recipeId: id, saved: isSaved } = latestRef.current;
        if (id === undefined || isSaved) return;
        const path = window.location.pathname;
        if (!path.startsWith("/user/")) return;
        if (path.startsWith(RESULT_PATH_PREFIX) || path === `${recipePath(id)}/cook`) return;
        requestUnsavedRecipeNotice(id);
      }, 0);
    };
  }, []);
}
