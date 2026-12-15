import { api, unwrap } from "@/api/client";
import type { MealPlanCalendarData, MealPlanDayData, ReplaceMealSlotData } from "@/api/meal-plans";

// 식단표 화면(MealPlanContainer)만 보내는 요청. 쿼리 키는 다른 화면도 무효화해서 app/_api/meal-plans.ts에 있다.

/** 월별 달력(API 39). month는 "2026-11". 완성(COMPLETED)된 식단표만 들어온다(생성 중·실패는 빠짐, #144) */
export async function fetchMealPlanCalendar(month: string): Promise<MealPlanCalendarData> {
  return unwrap(
    await api.GET("/api/v1/user/meal-plans/calendar", { params: { query: { month } } }),
  );
}

/** 날짜별 끼니(API 40). date는 "2026-11-17". 칸이 없으면 slots가 빈 목록 */
export async function fetchMealPlanDay(date: string): Promise<MealPlanDayData> {
  return unwrap(
    await api.GET("/api/v1/user/meal-plans/days/{date}", { params: { path: { date } } }),
  );
}

/** 식단 칸 삭제(API 41, #177). 오늘이나 그 뒤 칸만 지울 수 있다(지난 날은 PAST_DATE_NOT_ALLOWED) */
export async function deleteMealSlot(slotId: number): Promise<void> {
  unwrap(
    await api.DELETE("/api/v1/user/meal-plan-slots/{slotId}", { params: { path: { slotId } } }),
  );
}

/**
 * 식단 칸 레시피 교체(API 42, #177). AI가 새 레시피를 만들고, 성공할 때만 레시피 하루 횟수를 1회 쓴다
 * (횟수 초과 GENERATION_LIMIT_EXCEEDED, 재료 없음 MEAL_PLAN_NO_INGREDIENTS, AI 실패는 차감 없음).
 * 새 레시피의 부족한 재료는 장바구니에 담기고(cartAddedCount), 앞 레시피에서 담긴 바꾸지 않은 항목은 지워진다(#91)
 */
export async function replaceMealSlot(slotId: number): Promise<ReplaceMealSlotData> {
  return unwrap(
    await api.POST("/api/v1/user/meal-plan-slots/{slotId}/replace", {
      params: { path: { slotId } },
    }),
  );
}
