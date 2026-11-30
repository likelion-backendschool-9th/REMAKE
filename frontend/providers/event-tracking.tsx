"use client";

import { Suspense, useEffect, useRef } from "react";
import { usePathname } from "next/navigation";

import { env } from "@/lib/env";
import {
  createApiTransport,
  createMockTransport,
  screenFromPathname,
  setEventTransport,
  startEventTracking,
  trackScreenView,
} from "@/lib/events";

/**
 * 앱 전체 이벤트 수집(blueprint §11). AppProviders에서 화면보다 먼저 한 번 그린다.
 * app_opened(E01), 주소가 바뀔 때 screen_viewed(E02), 주기·화면 숨김·페이지 떠날 때 큐 내보내기.
 * 화면이 먼저 그려지는 모달 훅(useScreen)보다 앞서도록 children 앞에 둔다
 */
export function EventTracking() {
  return (
    <>
      <EventLifecycle />
      {/* cacheComponents에서 usePathname은 정해지지 않은 [id] 주소를 미리 그릴 때 멈추므로 Suspense로 감싼다 */}
      <Suspense fallback={null}>
        <RouteScreenTracker />
      </Suspense>
    </>
  );
}

function EventLifecycle() {
  useEffect(() => {
    // 실제 전송(POST /api/v1/user/events). 백엔드 없이 MSW로 개발할 때만 콘솔로 보여 주는 가짜를 쓴다
    setEventTransport(env.apiMocking ? createMockTransport() : createApiTransport());
    return startEventTracking();
  }, []);
  return null;
}

/** 주소가 바뀌면 그 주소의 화면 코드로 screen_viewed를 한 번 보낸다. 화면 코드가 없는 주소는 보내지 않는다 */
function RouteScreenTracker() {
  const pathname = usePathname();
  // 같은 주소에서 다시 그려지거나 StrictMode로 효과가 두 번 돌 때 중복을 막는다
  const lastPathnameRef = useRef<string | null>(null);

  useEffect(() => {
    if (lastPathnameRef.current === pathname) return;
    lastPathnameRef.current = pathname;
    const screen = screenFromPathname(pathname);
    if (screen) trackScreenView(screen);
  }, [pathname]);

  return null;
}
