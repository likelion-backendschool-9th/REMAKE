// 알림 서버 상태(API 43 요약). 알림 띠와 알림 화면이 같이 쓴다(blueprint §5 queryKey 위치).

import { queryOptions, useQuery } from "@tanstack/react-query";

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

/**
 * 상단 알림 띠에 넣을 값(API 43). 문구가 없으면 notice는 undefined라 띠를 그리지 않는다.
 * 미리보기처럼 notice를 직접 넘기는 화면은 enabled를 false로 두어 요청을 보내지 않는다.
 */
export function useNoticeBarQuery({ enabled }: { enabled: boolean }) {
  const query = useQuery({ ...notificationSummaryOptions, enabled });
  const latestMessage = query.data?.latestMessage;
  return {
    notice:
      query.data && latestMessage
        ? { message: latestMessage, unreadCount: query.data.unreadCount }
        : undefined,
    isLoading: enabled && query.isPending,
  };
}
