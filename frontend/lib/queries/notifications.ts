// 알림 서버 상태(API 43 요약). 알림 띠와 식단표 생성 감시가 같이 쓴다(blueprint §5 queryKey 위치).

import { keepPreviousData, queryOptions, useQuery } from "@tanstack/react-query";

import { api, unwrap } from "@/lib/api/client";
import { getMealPlanWatch } from "@/lib/meal-plan-generation-watch";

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

/** 알림이 없거나 요약을 못 받았을 때 띠에 보여 주는 문구(피그마에 없는 경우라 제안) */
export const EMPTY_NOTICE_MESSAGE = "새로운 알림이 없어요";

/**
 * 상단 알림 띠에 넣을 값(API 43). 띠는 알림이 없어도 그린다(알림 화면으로 가는 길, 헤더 높이 유지).
 * 알림이 없거나(latestMessage 없음) 요약 요청이 실패하면 기본 문구와 안 읽은 수 0(배지 없음)으로 그린다(isEmpty, 글자 text/placeholder).
 * 미리보기처럼 notice를 직접 넘기는 화면은 enabled를 false로 두어 요청을 보내지 않는다(notice는 undefined).
 * 식단표 생성 감시·결과 토스트는 MealPlanWatchHost(/user 레이아웃)가 담당한다. 이 훅은 띠 데이터만 맡는다.
 */
export function useNoticeBarQuery({ enabled }: { enabled: boolean }) {
  const query = useQuery({
    ...notificationSummaryOptions,
    enabled,
    // 탭·화면이 바뀌며 헤더가 다시 마운트돼도 직전 요약을 잠깐 유지해 알림 띠가 비지 않게 한다(#390)
    placeholderData: keepPreviousData,
    // 감시 중이면 띠도 같이 자주 다시 받아 새 알림이 바로 보이게 한다(#480)
    refetchInterval: () => (getMealPlanWatch() ? MEAL_PLAN_WATCH_INTERVAL_MS : false),
  });
  // 스켈레톤은 캐시에 아무 값도 없을 때만. 받아 둔 값이 있으면 다시 받는 동안에도 그 값을 보여
  // 탭 이동·페이지 전환마다 알림 띠가 깜박이지 않게 한다(#390 / PR #720)
  const isLoading = enabled && query.isPending && query.data === undefined;
  const unreadMessages = (query.data?.unreadMessages ?? []).filter((line) => line.length > 0);
  return {
    notice:
      enabled && !isLoading
        ? {
            message: query.data?.latestMessage || EMPTY_NOTICE_MESSAGE,
            messages: unreadMessages.length > 0 ? unreadMessages : undefined,
            unreadCount: query.data?.unreadCount ?? 0,
            isEmpty: !query.data?.latestMessage,
          }
        : undefined,
    isLoading,
  };
}
