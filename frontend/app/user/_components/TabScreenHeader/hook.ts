import { useSyncExternalStore } from "react";

import { useQuery } from "@tanstack/react-query";

import { MEAL_PLAN_WATCH_INTERVAL_MS, notificationSummaryOptions } from "@/api/notifications";
import { getMealPlanWatch } from "@/lib/meal-plan-generation-watch";

/** 알림이 없거나 요약을 못 받았을 때 띠에 보여 주는 문구(피그마에 없는 경우라 제안) */
const EMPTY_NOTICE_MESSAGE = "새로운 알림이 없어요";

const subscribeNothing = () => () => undefined;
const onClient = () => true;
const onServer = () => false;

/**
 * 상단 알림 띠에 넣을 값(API 43). 띠는 알림이 없어도 그린다(알림 화면으로 가는 길, 헤더 높이 유지).
 * 알림이 없거나(latestMessage 없음) 요약 요청이 실패하면 기본 문구와 안 읽은 수 0(배지 없음)으로 그린다(isEmpty, 글자 text/placeholder).
 * 미리보기처럼 notice를 직접 넘기는 화면은 enabled를 false로 두어 요청을 보내지 않는다(notice는 undefined).
 * 식단표 생성 감시·결과 토스트는 MealPlanWatchHost(/user 레이아웃)가 담당한다. 이 훅은 띠 데이터만 맡는다.
 * 앱을 새로 열면 요약은 하이드레이션 전에 미리 불러 둔다(lib/early-notice-summary). 그래서 하이드레이션 중에 값이 와 있을 수 있는데,
 * 서버 HTML은 스켈레톤이라 하이드레이션 첫 그림은 값과 상관없이 스켈레톤으로 두고 끝난 바로 뒤 값을 그린다(그림이 어긋나지 않게).
 */
export function useNoticeBarQuery({ enabled }: { enabled: boolean }) {
  const query = useQuery({
    ...notificationSummaryOptions,
    enabled,
    // 감시 중이면 띠도 같이 자주 다시 받아 새 알림이 바로 보이게 한다(#480)
    refetchInterval: () => (getMealPlanWatch() ? MEAL_PLAN_WATCH_INTERVAL_MS : false),
  });
  // 스켈레톤은 처음 받을 때만. 화면마다 헤더를 새로 그려 마운트마다 다시 받는데, 받아 둔 값이 있으면 그 값을 보이고,
  // 한 번 실패해 값이 없을 때(다시 받는 동안 pending으로 돌아감)도 탭을 옮길 때마다 스켈레톤이 깜빡이지 않게 기본 문구를 둔다
  const hydrated = useSyncExternalStore(subscribeNothing, onClient, onServer);
  const isLoading = enabled && (!hydrated || (query.isPending && query.errorUpdateCount === 0));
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
