"use client";

import { useEffect, useRef } from "react";
import { useRouter, useSearchParams } from "next/navigation";

import { pushForward, replaceTab } from "@/lib/nav-transition";

import { recipeResultPath } from "../../../../_lib/recipe-generation";
import { RECIPE_HOME_PATH } from "../../../_lib/recipe";

/** 다른 탭에서 생성했으면 돌아갈 레시피 홈을 먼저 확정한 뒤 결과 기록을 추가한다. */
export function CustomRecipeResultRedirect() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const resultId = searchParams.get("customResult");
  const pendingId = useRef<number | null>(null);

  useEffect(() => {
    if (resultId !== null) {
      const id = Number(resultId);
      if (!/^[1-9]\d*$/.test(resultId) || !Number.isSafeInteger(id)) return;
      pendingId.current = id;
      // 홈 기록의 중계 파라미터를 지워 뒤로 돌아왔을 때 다시 전송되지 않게 한다.
      replaceTab(router, RECIPE_HOME_PATH);
      return;
    }

    const id = pendingId.current;
    pendingId.current = null;
    if (id !== null) pushForward(router, recipeResultPath(id));
  }, [resultId, router]);

  return null;
}
