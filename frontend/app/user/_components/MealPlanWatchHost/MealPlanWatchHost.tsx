"use client";

import { useEffect, useSyncExternalStore } from "react";

import { useQuery, useQueryClient } from "@tanstack/react-query";

import { trackErrorShown } from "@/lib/events";
import { showFlashToast } from "@/lib/flash-toast";
import {
  getMealPlanWatch,
  setMealPlanWatchSeenLatestId,
  stopMealPlanWatch,
  subscribeMealPlanWatch,
} from "@/lib/meal-plan-generation-watch";
import { mealPlanKeys } from "@/lib/queries/meal-plans";
import {
  MEAL_PLAN_WATCH_INTERVAL_MS,
  notificationSummaryOptions,
} from "@/lib/queries/notifications";
import { usageQuotaKeys } from "@/lib/queries/usage-quotas";

type Summary = {
  latestId?: number | null;
  latestType?: "EXPIRY_SOON" | "EXPIRED" | "MEAL_PLAN_COMPLETED" | "MEAL_PLAN_FAILED" | null;
  latestMealPlanId?: number | null;
};

function mealPlanResultToast(
  summary: Summary,
  mealPlanId: number,
): { message: string; variant: "success" | "error" } | null {
  if (summary.latestType === "MEAL_PLAN_COMPLETED" && summary.latestMealPlanId === mealPlanId) {
    return { message: "식단표가 완성됐어요", variant: "success" };
  }
  if (summary.latestType === "MEAL_PLAN_FAILED") {
    return { message: "식단표를 만들지 못했어요", variant: "error" };
  }
  return null;
}

/**
 * /user 레이아웃에 한 번 둔다. 식단표 생성 감시·결과 토스트·식단표/횟수 갱신을 알림 띠와 분리한다.
 * 알림 띠가 없는 화면(설정 등)에서도 결과가 오면 FlashToastHost로 토스트를 띄운다.
 */
export function MealPlanWatchHost() {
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
      if (toast.variant === "error") trackErrorShown("MEAL_PLAN_FAILED");
      void queryClient.invalidateQueries({ queryKey: mealPlanKeys.all });
      void queryClient.invalidateQueries({ queryKey: usageQuotaKeys.all });
    };

    if (watch.seenLatestId === null) {
      // 기준이 없을 때: 접수한 식단표의 완성만 바로 인정. 실패·다른 알림은 예전 잔여일 수 있어 기준으로만 잡는다.
      if (
        summary.latestType === "MEAL_PLAN_COMPLETED" &&
        summary.latestMealPlanId === watch.mealPlanId
      ) {
        finishWithToast({ message: "식단표가 완성됐어요", variant: "success" });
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

  return null;
}
