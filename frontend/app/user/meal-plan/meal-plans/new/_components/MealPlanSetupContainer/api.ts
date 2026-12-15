import { api, unwrap } from "@/api/client";
import type { GenerateMealPlanBody } from "@/api/meal-plans";

// 식단표 생성 화면(MealPlanSetupContainer)만 보내는 요청

/**
 * 식단표 생성 접수(API 38). 202는 접수일 뿐 완성이 아니다(서버 작업이 끝나면 완료·실패 알림).
 * 실패(409 MEAL_PLAN_OVERLAP·MEAL_PLAN_IN_PROGRESS, 횟수 초과 등)는 ApiError로 던진다
 */
export async function generateMealPlan(body: GenerateMealPlanBody) {
  return unwrap(await api.POST("/api/v1/user/meal-plans/generate", { body }));
}
