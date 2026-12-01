// 식단표 서버 상태(API 38 생성 접수, 39 달력, 40 하루 식단). 식단표 화면·생성 화면이 같이 쓴다(blueprint §5 queryKey 위치).

import { useEffect } from "react";

import { useMutation, useQueries, useQuery, useQueryClient } from "@tanstack/react-query";

import { api, unwrap } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";
import { markTestTaskAuto } from "@/lib/test-session";

export type MealPlanCalendarData = components["schemas"]["MealPlanCalendarResponse"];
export type MealPlanDayData = components["schemas"]["MealPlanDayResponse"];
export type GenerateMealPlanBody = components["schemas"]["GenerateMealPlanRequest"];

export const mealPlanKeys = {
  all: ["meal-plans"] as const,
  calendar: (month: string) => [...mealPlanKeys.all, "calendar", month] as const,
  day: (date: string) => [...mealPlanKeys.all, "day", date] as const,
};

/** 월별 달력(API 39) 조회 옵션. useQuery·useQueries가 같은 키·함수를 쓰게 한곳에서 둔다 */
export function mealPlanCalendarQueryOptions(month: string) {
  return {
    queryKey: mealPlanKeys.calendar(month),
    queryFn: async (): Promise<MealPlanCalendarData> =>
      unwrap(
        await api.GET("/api/v1/user/meal-plans/calendar", {
          params: { query: { month } },
        }),
      ),
    staleTime: 30_000,
  };
}

/**
 * 월별 달력(API 39). month는 "2026-11". 완성(COMPLETED)된 식단표만 들어온다(생성 중·실패는 빠짐, #144).
 * 식단표 생성이 끝나면 알림으로 알 수 있을 뿐 화면이 기다리지 않으므로 오래 두지 않는다(30초). 같은 달을 화면 안에서
 * 두 곳이 함께 읽을 때(처음 달·알림 진입) 한 번만 받게 0이 아니라 30초로 둔다. 생성 접수 뒤에는 무효화한다
 */
export function useMealPlanCalendarQuery(month: string | null, options?: { enabled?: boolean }) {
  const query = useQuery({
    ...mealPlanCalendarQueryOptions(month ?? ""),
    enabled: (options?.enabled ?? true) && month !== null,
  });
  useAutoCheckMealPlan(hasMeals(query.data));
  return query;
}

function hasMeals(data: MealPlanCalendarData | undefined) {
  return (data?.datesWithMeals.length ?? 0) > 0;
}

/**
 * 사용성 테스트(#453): 식단이 들어 있는 달력이 화면에 들어오면(알림으로 들어와도 같은 달력을 읽는다) 식단표 과제를 자동 체크한다.
 * 테스트 중이 아니면 아무 일도 하지 않는다.
 */
function useAutoCheckMealPlan(seen: boolean) {
  useEffect(() => {
    if (seen) markTestTaskAuto("meal-plan");
  }, [seen]);
}

/**
 * 여러 달 달력을 한꺼번에 받는다(완료 알림 ?mealPlanId=로 시작일을 찾을 때).
 * months 순서대로 받으며, 같은 옵션을 useMealPlanCalendarQuery와 공유한다
 */
export function useMealPlanCalendarQueries(months: string[]) {
  const queries = useQueries({
    queries: months.map((month) => mealPlanCalendarQueryOptions(month)),
  });
  useAutoCheckMealPlan(queries.some((query) => hasMeals(query.data)));
  return queries;
}

/** 날짜별 끼니(API 40). date는 "2026-11-17". 칸이 없으면 slots가 빈 목록 */
export function useMealPlanDayQuery(date: string | null, options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: mealPlanKeys.day(date ?? ""),
    queryFn: async (): Promise<MealPlanDayData> =>
      unwrap(
        await api.GET("/api/v1/user/meal-plans/days/{date}", {
          params: { path: { date: date ?? "" } },
        }),
      ),
    enabled: (options?.enabled ?? true) && date !== null,
    staleTime: 30_000,
  });
}

/**
 * 식단표 생성 접수(API 38). 202는 접수일 뿐 완성이 아니다(서버 작업이 끝나면 완료·실패 알림).
 * 실패(409 MEAL_PLAN_OVERLAP·MEAL_PLAN_IN_PROGRESS, 횟수 초과 등)는 ApiError로 던진다.
 * 횟수는 서버 작업이 성공해야 차감되므로 여기서 남은 횟수 캐시를 바꾸지 않는다. 달력은 다음에 열 때 새로 받는다
 */
export function useGenerateMealPlanMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (body: GenerateMealPlanBody) =>
      unwrap(await api.POST("/api/v1/user/meal-plans/generate", { body })),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: mealPlanKeys.all }),
  });
}
