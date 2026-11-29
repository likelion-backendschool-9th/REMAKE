// 알림 서버 상태(API 43 요약). 알림 띠와 알림 화면이 같이 쓴다(blueprint §5 queryKey 위치).

import { queryOptions } from "@tanstack/react-query";

import { api, unwrap } from "@/lib/api/client";

export const notificationKeys = {
  all: ["notifications"] as const,
  summary: () => [...notificationKeys.all, "summary"] as const,
  list: () => [...notificationKeys.all, "list"] as const,
};

/** 가장 최근 알림 문구와 안 읽은 수(API 43, 상단 알림 띠용) */
export const notificationSummaryOptions = queryOptions({
  queryKey: notificationKeys.summary(),
  queryFn: async () => unwrap(await api.GET("/api/v1/user/notifications/summary")),
});
