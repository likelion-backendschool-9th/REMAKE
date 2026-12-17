// 식단표 타입과 쿼리 키(API 38 생성 접수, 39 달력, 40 하루 식단, 41 칸 삭제, 42 칸 레시피 교체).
// 식단표 화면·생성 화면·레시피 생성·식단표 생성 감시가 같은 키로 무효화한다(blueprint §5 queryKey 위치).
// 요청 함수와 쿼리 훅은 쓰는 화면의 컴포넌트 폴더(api.ts·hook.ts)에 있다.

import type { components } from "@/api/schema";

export type MealPlanCalendarData = components["schemas"]["MealPlanCalendarResponse"];
export type MealPlanDayData = components["schemas"]["MealPlanDayResponse"];
export type GenerateMealPlanBody = components["schemas"]["GenerateMealPlanRequest"];
export type ReplaceMealSlotData = components["schemas"]["ReplaceMealSlotResponse"];

export const mealPlanKeys = {
  all: ["meal-plans"] as const,
  calendar: (month: string) => [...mealPlanKeys.all, "calendar", month] as const,
  days: () => [...mealPlanKeys.all, "day"] as const,
  day: (date: string) => [...mealPlanKeys.days(), date] as const,
};
