"use client";

import { useCallback } from "react";
import { useRouter } from "next/navigation";

import { replaceBack } from "@/lib/nav-transition";

/**
 * 이전 화면으로 돌아가는 함수를 돌려준다. 이 탭에 이전 기록이 없으면(주소로 바로 들어옴, 앱을 그 화면으로 엶)
 * 뒤로 갈 곳이 없으므로 fallbackHref로 replace한다.
 * history.back()은 transitionTypes를 못 붙여 슬라이드가 없고, fallback만 nav-back replace다(#390).
 * SubHeader ←는 이 훅을 쓰고, 고정 부모로 Link push하지 않는다(기록·도착지 유지).
 */
export function useGoBack(fallbackHref: string) {
  const router = useRouter();
  return useCallback(() => {
    if (window.history.length > 1) router.back();
    else replaceBack(router, fallbackHref);
  }, [router, fallbackHref]);
}
