"use client";

import { useSyncExternalStore } from "react";

import { isTestingInThisTab, subscribeTestEntered, subscribeTestSession } from "@/lib/test-session";

function subscribe(listener: () => void) {
  const offSession = subscribeTestSession(listener);
  const offEntered = subscribeTestEntered(listener);
  return () => {
    offSession();
    offEntered();
  };
}

/**
 * 이 탭에서 1·2차 테스트를 진행 중인지(테스트 세션이 있고 이 탭에서 /test를 열었음, isTestingInThisTab).
 * 서버 렌더와 첫 화면에서는 false다. 테스트 중에만 화면을 바꿀 때 쓴다(예: 영수증 다시 찍기 대신 목록으로, 과제 토스트, #480).
 * 테스트 세션만 보면 /test를 한 번 써 본 브라우저에서 일반 계정에도 적용되므로 이 탭 표시까지 본다. 테스트가 끝나면 쓰는 곳과 함께 지운다(#379).
 */
export function useHasTestSession(): boolean {
  return useSyncExternalStore(subscribe, isTestingInThisTab, () => false);
}
