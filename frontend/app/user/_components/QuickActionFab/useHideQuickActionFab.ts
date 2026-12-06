"use client";

import { useEffect } from "react";

// 주소는 그대로인데 화면 전체가 다른 상태로 바뀔 때(예: 레시피 홈의 생성 중·실패 화면) 빠른 사용 버튼을 숨긴다.
// html에 data-quick-actions-hidden을 달고, 숨겨 달라는 곳이 모두 사라지면 뗀다(QuickActionFab.module.css).
const HIDDEN_ATTR = "data-quick-actions-hidden";
let hideCount = 0;

/** active인 동안 빠른 사용 버튼을 숨긴다 */
export function useHideQuickActionFab(active = true) {
  useEffect(() => {
    if (!active) return;
    hideCount += 1;
    document.documentElement.setAttribute(HIDDEN_ATTR, "");
    return () => {
      hideCount -= 1;
      if (hideCount === 0) document.documentElement.removeAttribute(HIDDEN_ATTR);
    };
  }, [active]);
}
