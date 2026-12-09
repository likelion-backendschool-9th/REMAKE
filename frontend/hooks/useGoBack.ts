"use client";

import { useCallback } from "react";
import { useRouter } from "next/navigation";

import { replaceBack } from "@/lib/nav-transition";

/**
 * 이전(부모) 화면으로 돌아가는 함수를 돌려준다.
 * Issue #390: 상단 ←는 반대 방향 슬라이드(`nav-back`)가 있어야 한다.
 * `router.back()`/`history.back()`은 `transitionTypes`를 받지 않으므로(Next 문서),
 * 부모 주소로 `replaceBack`한다. `Link`/`push`가 아니라서 기록을 새로 쌓지 않는다.
 * 브라우저·OS 뒤로 가기는 여전히 타입이 없어 슬라이드하지 않는다.
 */
export function useGoBack(fallbackHref: string) {
  const router = useRouter();
  return useCallback(() => {
    replaceBack(router, fallbackHref);
  }, [router, fallbackHref]);
}
