"use client";

import { useCallback } from "react";
import { useRouter } from "next/navigation";

/**
 * 이전 화면으로 돌아가는 함수를 돌려준다. 이 탭에 이전 기록이 없으면(주소로 바로 들어옴, 앱을 그 화면으로 엶)
 * 뒤로 갈 곳이 없으므로 fallbackHref로 바꿔 간다.
 */
export function useGoBack(fallbackHref: string) {
  const router = useRouter();
  return useCallback(() => {
    if (window.history.length > 1) router.back();
    else router.replace(fallbackHref);
  }, [router, fallbackHref]);
}
