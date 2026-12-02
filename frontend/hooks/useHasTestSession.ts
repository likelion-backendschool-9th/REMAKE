"use client";

import { useSyncExternalStore } from "react";

import { getTestSession, subscribeTestSession } from "@/lib/test-session";

/**
 * 이 기기에서 1·2차 테스트를 진행 중인지(/test로 테스트 계정 로그인). 서버 렌더와 첫 화면에서는 false다.
 * 테스트 중에만 화면을 바꿀 때 쓴다(예: 영수증 다시 찍기 숨김, #480). 테스트가 끝나면 쓰는 곳과 함께 지운다(#379).
 */
export function useHasTestSession(): boolean {
  return useSyncExternalStore(
    subscribeTestSession,
    () => getTestSession() !== null,
    () => false,
  );
}
