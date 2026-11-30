// 식단표 공용 쿼리 키(API 39~42).
// 오늘 식단 칸에서 연 레시피로 요리 완료(API 32)했을 때 식단 캘린더·하루 식단 캐시를 함께 무효화한다.

export const mealPlanKeys = {
  all: ["meal-plans"] as const,
  calendar: (month?: string) => ["meal-plans", "calendar", month ?? "current"] as const,
  day: (date: string) => ["meal-plans", "day", date] as const,
};
