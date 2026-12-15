// 알림 쿼리 키와 요약(API 43) 조회 옵션. 알림 띠·알림 목록·식단표 생성 감시가 같이 쓴다(blueprint §5 queryKey 위치).
// 알림 띠 훅은 TabScreenHeader/hook.ts, 목록·읽음 처리는 NotificationsScreen(api.ts·hook.ts)에 있다.

import { queryOptions } from "@tanstack/react-query";

import { api, unwrap } from "@/api/client";

export const notificationKeys = {
  all: ["notifications"] as const,
  summary: () => [...notificationKeys.all, "summary"] as const,
  list: () => [...notificationKeys.all, "list"] as const,
};

/** 가장 최근 알림과 안 읽은 수(API 43, 상단 알림 띠·식단표 감시용) */
export const notificationSummaryOptions = queryOptions({
  queryKey: notificationKeys.summary(),
  queryFn: async () => unwrap(await api.GET("/api/v1/user/notifications/summary")),
});

/** 식단표 생성을 기다리는 동안 알림 요약을 다시 받는 간격(#480) */
export const MEAL_PLAN_WATCH_INTERVAL_MS = 5000;
