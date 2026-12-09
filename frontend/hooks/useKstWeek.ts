"use client";

import { useSyncExternalStore } from "react";

import { kstWeekStart, msUntilNextKstWeek } from "@/lib/kst-week";

// 화면을 계속 열어 둔 채 KST 월요일 0시가 지나거나, 백그라운드에서 돌아왔을 때 주가 바뀐 것을 알린다.
// 백그라운드 탭은 타이머가 늦게 돌 수 있어 화면 복귀·포커스·온라인 복귀 때도 다시 센다.

let current: string | null = null;
let timer: ReturnType<typeof setTimeout> | undefined;
const listeners = new Set<() => void>();
const RECHECK_EVENTS = ["focus", "pageshow", "online"] as const;

function recheck() {
  const next = kstWeekStart();
  const changed = next !== current;
  current = next;
  clearTimeout(timer);
  timer = setTimeout(recheck, msUntilNextKstWeek());
  if (changed) listeners.forEach((listener) => listener());
}

function onVisibilityChange() {
  if (document.visibilityState === "visible") recheck();
}

function subscribe(listener: () => void) {
  listeners.add(listener);
  if (listeners.size === 1) {
    recheck();
    document.addEventListener("visibilitychange", onVisibilityChange);
    RECHECK_EVENTS.forEach((type) => window.addEventListener(type, recheck));
  }
  return () => {
    listeners.delete(listener);
    if (listeners.size > 0) return;
    clearTimeout(timer);
    timer = undefined;
    document.removeEventListener("visibilitychange", onVisibilityChange);
    RECHECK_EVENTS.forEach((type) => window.removeEventListener(type, recheck));
  };
}

function getSnapshot() {
  current ??= kstWeekStart();
  return current;
}

/** 서버 렌더(프리렌더)에서는 지금 시각을 읽지 않는다. 브라우저에서 바로 실제 주로 바뀐다. */
function getServerSnapshot() {
  return null;
}

/**
 * 지금 KST 주의 월요일 날짜("2026-12-07"). 서버 렌더 중에는 null.
 * 주가 바뀌면 새 값으로 다시 그려지므로 쿼리 키에 넣어 이전 주 캐시·커서를 새 주와 섞지 않는다.
 */
export function useKstWeek(): string | null {
  return useSyncExternalStore(subscribe, getSnapshot, getServerSnapshot);
}
