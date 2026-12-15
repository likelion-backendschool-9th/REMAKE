"use client";

import { useEffect, useRef } from "react";

import { pushScreenOverlay, type ScreenCode, trackScreenView } from "@/lib/events";

/**
 * 주소가 따로 없는 화면(모달·시트·화면 안 상태, app/_lib/events/screens.ts)이 보이는 동안 지금 화면 코드를 바꾼다.
 * 열릴 때 screen_viewed를 한 번 보내고, 열려 있는 동안 이벤트의 screen과 API 요청의 X-Screen이 이 코드가 된다.
 * 닫히면 아래 화면으로 돌아가며, 아래 화면의 screen_viewed는 다시 보내지 않는다.
 * 예: useScreen("logout_modal", modal === "logout")
 */
export function useScreen(screen: ScreenCode, active = true) {
  // 개발 모드(StrictMode)에서 효과가 두 번 돌아도 한 번만 세려고 기억해 둔다
  const trackedRef = useRef(false);

  useEffect(() => {
    if (!active) {
      trackedRef.current = false;
      return;
    }
    const pop = pushScreenOverlay(screen);
    if (!trackedRef.current) {
      trackedRef.current = true;
      trackScreenView(screen);
    }
    return pop;
  }, [screen, active]);
}
