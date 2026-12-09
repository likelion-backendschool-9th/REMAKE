import { useEffect, useSyncExternalStore } from "react";

import { useQuery, useQueryClient } from "@tanstack/react-query";

import { mealPlanKeys } from "@/api/meal-plans";
import { MEAL_PLAN_WATCH_INTERVAL_MS, notificationSummaryOptions } from "@/api/notifications";
import { usageQuotaKeys } from "@/api/usage-quotas";
import { showFlashToast } from "@/lib/flash-toast";
import {
  getMealPlanWatch,
  setMealPlanWatchSeenLatestId,
  stopMealPlanWatch,
  subscribeMealPlanWatch,
} from "@/lib/meal-plan-generation-watch";

type Summary = {
  latestId?: number | null;
  latestType?:
    | "EXPIRY_SOON"
    | "EXPIRED"
    | "MEAL_PLAN_COMPLETED"
    | "MEAL_PLAN_FAILED"
    | "RECIPE_EXPIRING"
    | null;
  latestMealPlanId?: number | null;
};

function mealPlanResultToast(
  summary: Summary,
  mealPlanId: number,
): { message: string; variant: "success" | "error" } | null {
  if (summary.latestMealPlanId !== mealPlanId) return null;
  if (summary.latestType === "MEAL_PLAN_COMPLETED") {
    return { message: "식단표가 완성됐어요", variant: "success" };
  }
  if (summary.latestType === "MEAL_PLAN_FAILED") {
    return { message: "식단표를 만들지 못했어요", variant: "error" };
  }
  return null;
}

/** 식단표 생성을 감시하는 동안 알림 요약을 자주 받아, 접수한 식단표의 완성·실패가 오면 토스트를 띄우고 식단표·횟수 캐시를 갱신한다 */
export function useMealPlanWatch() {
  const queryClient = useQueryClient();
  const watch = useSyncExternalStore(subscribeMealPlanWatch, getMealPlanWatch, () => null);
  const query = useQuery({
    ...notificationSummaryOptions,
    enabled: watch !== null,
    refetchInterval: watch ? MEAL_PLAN_WATCH_INTERVAL_MS : false,
  });
  const summary = query.data;

  useEffect(() => {
    if (!watch || !summary) return;
    const latestId = summary.latestId ?? null;

    const finishWithToast = (toast: { message: string; variant: "success" | "error" }) => {
      stopMealPlanWatch();
      showFlashToast(toast.message, toast.variant);
      // 실패 집계는 서버 E54가 errors.md 코드로 이미 보낸다. 여기 토스트는 결과 안내라
      // E03(error_shown)을 보내지 않는다(알림 type만 있어 MEAL_PLAN_NO_INGREDIENTS·AI_*를 구분할 수 없음).
      void queryClient.invalidateQueries({ queryKey: mealPlanKeys.all });
      void queryClient.invalidateQueries({ queryKey: usageQuotaKeys.all });
    };

    if (watch.seenLatestId === null) {
      // 기준이 없을 때: 접수한 식단표의 완성·실패만 바로 인정. 다른 알림은 기준으로만 잡는다.
      const firstToast = mealPlanResultToast(summary, watch.mealPlanId);
      if (firstToast) {
        finishWithToast(firstToast);
        return;
      }
      if (latestId !== null) setMealPlanWatchSeenLatestId(latestId);
      return;
    }

    if (latestId === null || latestId === watch.seenLatestId) return;

    const toast = mealPlanResultToast(summary, watch.mealPlanId);
    if (toast) {
      finishWithToast(toast);
      return;
    }
    // 소비기한 알림 등 무관한 변화: 기준 id만 갱신하고 감시는 유지
    setMealPlanWatchSeenLatestId(latestId);
  }, [watch, summary, queryClient]);
}
