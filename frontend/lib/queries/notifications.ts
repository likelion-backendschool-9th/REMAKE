// 알림 서버 상태(API 43 요약). 알림 띠와 알림 화면이 같이 쓴다(blueprint §5 queryKey 위치).

import { useEffect, useSyncExternalStore } from "react";

import { queryOptions, useQuery, useQueryClient } from "@tanstack/react-query";

import { api, unwrap } from "@/lib/api/client";
import { showFlashToast } from "@/lib/flash-toast";
import {
  getMealPlanWatch,
  setMealPlanWatchBaseline,
  stopMealPlanWatch,
  subscribeMealPlanWatch,
} from "@/lib/meal-plan-generation-watch";

import { mealPlanKeys } from "./meal-plans";
import { usageQuotaKeys } from "./usage-quotas";

/**
 * 식단표 생성 결과 알림인지 보고 토스트 문구·종류를 고른다.
 * API 43에는 type이 없어 완성·실패 문구(domain-rules 5·6)로 구분한다.
 * 장바구니 개수 등은 알림 띠에만 두고, 토스트는 짧은 결과만 보여 준다(별도 개수 토스트 없음).
 */
function mealPlanResultToast(message: string | null | undefined): {
  message: string;
  variant: "success" | "error";
} | null {
  if (!message) return null;
  if (message.includes("식단표가 완성됐어요")) {
    return { message: "식단표가 완성됐어요", variant: "success" };
  }
  if (message.includes("식단표를 만들지 못했어요")) {
    return { message: "식단표를 만들지 못했어요", variant: "error" };
  }
  return null;
}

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

/** 알림 요약을 비교용 문자열(안 읽은 수|최근 문구)로 만든다. 식단표 생성 기다리기(#480)의 기준과 비교에 쓴다 */
export function noticeSignature(summary: { unreadCount: number; latestMessage?: string | null }) {
  return `${summary.unreadCount}|${summary.latestMessage ?? ""}`;
}

/** 식단표 생성을 기다리는 동안 알림 요약을 다시 받는 간격(#480) */
const MEAL_PLAN_WATCH_INTERVAL_MS = 5000;

/** 알림이 없거나 요약을 못 받았을 때 띠에 보여 주는 문구(피그마에 없는 경우라 제안) */
export const EMPTY_NOTICE_MESSAGE = "새로운 알림이 없어요";

/**
 * 상단 알림 띠에 넣을 값(API 43). 띠는 알림이 없어도 그린다(알림 화면으로 가는 길, 헤더 높이 유지).
 * 알림이 없거나(latestMessage 없음) 요약 요청이 실패하면 기본 문구와 안 읽은 수 0(배지 없음)으로 그린다(isEmpty, 글자 text/placeholder).
 * 미리보기처럼 notice를 직접 넘기는 화면은 enabled를 false로 두어 요청을 보내지 않는다(notice는 undefined).
 * 식단표 생성을 기다리는 동안(lib/meal-plan-generation-watch)은 5초마다 다시 받아, 같은 화면에 있어도 완료·실패 알림이 바로 보이게 한다(#480).
 * 새 알림이 오면 기다리기를 멈추고 식단표·남은 횟수를 다시 받으며, 완성·실패면 FlashToastHost로 결과 토스트를 띄운다.
 */
export function useNoticeBarQuery({ enabled }: { enabled: boolean }) {
  const queryClient = useQueryClient();
  const watch = useSyncExternalStore(subscribeMealPlanWatch, getMealPlanWatch, () => null);
  const query = useQuery({
    ...notificationSummaryOptions,
    enabled,
    // 받을 때마다 다시 묻는다: 10분이 지나 기다리기가 끝나면 화면이 다시 그려지지 않아도 멈춘다
    refetchInterval: () => (getMealPlanWatch() ? MEAL_PLAN_WATCH_INTERVAL_MS : false),
  });
  const signature = query.data ? noticeSignature(query.data) : null;
  const latestMessage = query.data?.latestMessage;
  useEffect(() => {
    if (!enabled || !watch || signature === null) return;
    if (watch.baseline === null) {
      setMealPlanWatchBaseline(signature);
      return;
    }
    if (signature === watch.baseline) return;
    const toast = mealPlanResultToast(latestMessage);
    stopMealPlanWatch();
    if (toast) showFlashToast(toast.message, toast.variant);
    void queryClient.invalidateQueries({ queryKey: mealPlanKeys.all });
    void queryClient.invalidateQueries({ queryKey: usageQuotaKeys.all });
  }, [enabled, watch, signature, latestMessage, queryClient]);
  // 스켈레톤은 처음 받을 때만. 화면마다 헤더를 새로 그려 마운트마다 다시 받는데, 받아 둔 값이 있으면 그 값을 보이고,
  // 한 번 실패해 값이 없을 때(다시 받는 동안 pending으로 돌아감)도 탭을 옮길 때마다 스켈레톤이 깜빡이지 않게 기본 문구를 둔다
  const isLoading = enabled && query.isPending && query.errorUpdateCount === 0;
  return {
    notice:
      enabled && !isLoading
        ? {
            message: query.data?.latestMessage || EMPTY_NOTICE_MESSAGE,
            unreadCount: query.data?.unreadCount ?? 0,
            isEmpty: !query.data?.latestMessage,
          }
        : undefined,
    isLoading,
  };
}
