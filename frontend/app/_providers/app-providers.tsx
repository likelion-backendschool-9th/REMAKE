"use client";

import { type ReactNode, useEffect } from "react";

import { SerwistProvider } from "@serwist/turbopack/react";
import { QueryClientProvider } from "@tanstack/react-query";
import { ReactQueryDevtools } from "@tanstack/react-query-devtools";
import { NuqsAdapter } from "nuqs/adapters/next/app";

import { setAuthFailureHandler } from "@/api/fetch";
import { redirectToLogin } from "@/lib/auth/login-redirect";
import { prefetchNoticeSummaryOnFirstLoad } from "@/lib/early-notice-summary";
import { env } from "@/lib/env";
import { initPageScrollbar } from "@/lib/page-scrollbar";
import { getQueryClient } from "@/lib/query-client";
import { initSmoothScroll } from "@/lib/smooth-scroll";

import { prefetchMealPlanOnFirstLoad } from "../user/meal-plan/calendar/_lib/early-meal-plan";
import { EventTracking } from "./event-tracking";
import { MswProvider } from "./msw-provider";

// 상단 탭 화면을 새로 열면 알림 띠 요약을 하이드레이션 전에 부른다(lib/early-notice-summary). 브라우저에서 이 모듈을 처음 읽을 때 한 번
prefetchNoticeSummaryOnFirstLoad(getQueryClient);
// 식단표를 새로 열면 달력과 오늘 식단을 하이드레이션 전에 함께 부른다(user/meal-plan/calendar/_lib/early-meal-plan)
prefetchMealPlanOnFirstLoad(getQueryClient);

export function AppProviders({ children }: { children: ReactNode }) {
  const queryClient = getQueryClient();

  // 문서 스크롤바를 겹쳐 그리는 스크롤바로 바꾼다(시트가 열려도 화면이 좌우로 움직이지 않게, lib/page-scrollbar)
  useEffect(() => initPageScrollbar(), []);

  // PC 마우스 휠과 폰 터치 스크롤을 부드럽게 이어 준다(lib/smooth-scroll)
  useEffect(() => initSmoothScroll(), []);

  // 로그인이 풀리면(refresh 실패·로그인 없음·계정 정지) 쿼리 캐시를 비우고 로그인 화면으로 보낸다(blueprint §5, #548)
  useEffect(
    () => setAuthFailureHandler((code) => redirectToLogin(queryClient, { reason: code })),
    [queryClient],
  );

  return (
    // 개발 중이거나 MSW 사용 중에는 Serwist 서비스 워커를 끈다 (같은 scope 충돌 방지)
    <SerwistProvider
      swUrl="/serwist/sw.js"
      disable={process.env.NODE_ENV === "development" || env.apiMocking}
    >
      <QueryClientProvider client={queryClient}>
        <NuqsAdapter>
          <MswProvider>
            {/* 이벤트 수집(app_opened·screen_viewed·큐 내보내기). 화면의 모달 훅보다 먼저 돌도록 children 앞에 둔다 */}
            <EventTracking />
            {children}
          </MswProvider>
        </NuqsAdapter>
        <ReactQueryDevtools initialIsOpen={false} />
      </QueryClientProvider>
    </SerwistProvider>
  );
}
