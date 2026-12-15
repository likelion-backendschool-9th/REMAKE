// 요리 완료(API 32) 후 냉장고(p2) 이동 및 추천 바텀시트(#325)·E50 이벤트 연동 계약.
// 추천 응답은 전용 API·테이블 없이 recipe_id·recommended만 공통 이벤트 트래커(E50, P0)로 보낸다.

import { track } from "@/lib/events";

/** 냉장고(p2) 기본 경로 */
export const FRIDGE_INGREDIENTS_PATH = "/user/fridge/ingredients";

/** 냉장고(p2)에서 "이 레시피 어땠나요?" 바텀시트를 열 레시피 ID 쿼리 키(#325 연결용) */
export const COOK_FEEDBACK_QUERY_KEY = "cookFeedbackRecipeId";

/** 요리 완료(API 32) 성공 시 화면 전환/바텀시트 콜백(#325)에 넘기는 결과 */
export type CookCompletePayload = {
  recipeId: number;
  deductedCount: number;
  mealPlanSlotId: number | null;
};

/** 요리 완료 뒤 냉장고(p2)로 이동할 주소. 추천 바텀시트 대상 recipeId를 쿼리로 넘긴다 */
export function buildFridgeAfterCookHref(recipeId: number): string {
  if (!Number.isInteger(recipeId) || recipeId <= 0) return FRIDGE_INGREDIENTS_PATH;
  return `${FRIDGE_INGREDIENTS_PATH}?${COOK_FEEDBACK_QUERY_KEY}=${recipeId}`;
}

/** 냉장고(p2)에서 쿼리 파라미터로 받은 추천 바텀시트 대상 recipeId를 양의 정수로 읽는다 */
export function parseCookFeedbackRecipeId(
  raw: string | string[] | null | undefined,
): number | null {
  const value = Array.isArray(raw) ? raw[0] : raw;
  return value && /^[1-9]\d*$/.test(value) ? Number(value) : null;
}

/**
 * E50 cook_feedback_answered (CLIENT, P0).
 * 냉장고(p2)의 "이 레시피 어땠나요?" 바텀시트(#325)에서 보내기를 눌렀을 때 부른다.
 */
export function submitCookFeedback(recipeId: number, recommended: boolean): void {
  if (!Number.isInteger(recipeId) || recipeId <= 0) return;
  track("cook_feedback_answered", {
    recipe_id: recipeId,
    recommended,
  });
}
