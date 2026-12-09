"use client";

import { useCallback } from "react";
import { useRouter } from "next/navigation";

import { replaceBack } from "@/lib/nav-transition";

/**
 * 이전 화면으로 돌아가는 함수를 돌려준다.
 * 이 탭에 이전 기록이 있으면 `router.back()`(기기 뒤로 가기와 같음, transitionTypes 불가 → 슬라이드 없음).
 * 기록이 없을 때만(주소로 바로 들어옴) fallbackHref로 `replaceBack`해 `nav-back` 슬라이드한다(#390, PR #720 리뷰).
 * SubHeader ←는 이 훅을 쓰고, 고정 부모로 Link/`push`하지 않는다(기록·도착지 유지).
 */
export function useGoBack(fallbackHref: string) {
  const router = useRouter();
  return useCallback(() => {
    if (window.history.length > 1) router.back();
    else replaceBack(router, fallbackHref);
  }, [router, fallbackHref]);
}
