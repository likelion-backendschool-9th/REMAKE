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

/** 알림이 없거나 요약을 못 받았을 때 띠에 보여 주는 문구(피그마에 없는 경우라 제안) */
export const EMPTY_NOTICE_MESSAGE = "새로운 알림이 없어요";

/**
 * 상단 알림 띠에 넣을 값(API 43). 띠는 알림이 없어도 그린다(알림 화면으로 가는 길, 헤더 높이 유지).
 * 알림이 없거나(latestMessage 없음) 요약 요청이 실패하면 기본 문구와 안 읽은 수 0(배지 없음)으로 그린다.
 * 미리보기처럼 notice를 직접 넘기는 화면은 enabled를 false로 두어 요청을 보내지 않는다(notice는 undefined).
 */
export function useNoticeBarQuery({ enabled }: { enabled: boolean }) {
  const query = useQuery({ ...notificationSummaryOptions, enabled });
  const isLoading = enabled && query.isPending;
  return {
    notice:
      enabled && !isLoading
        ? {
            message: query.data?.latestMessage || EMPTY_NOTICE_MESSAGE,
            unreadCount: query.data?.unreadCount ?? 0,
          }
        : undefined,
    isLoading,
  };
}
