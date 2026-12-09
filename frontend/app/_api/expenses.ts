// 소비(나의 소비) 타입과 쿼리 키(API 25 월별 소비 패턴, API 26 일별 품목, API 72 그 달 버린 식재료).
// 값은 영수증 품목 + 가격이 있는 직접 등록 재료의 합이라, 이 값이 바뀔 수 있는 요청(영수증 삭제·등록, 가격 있는 재료 추가,
// 재료 폐기)이 성공하면 expenseKeys.all을 무효화한다. 달·날이 바뀌면 키가 달라 이전 값이 새 달·날에 섞이지 않는다.
// 요청 함수와 쿼리 훅은 나의 소비·버린 식재료 화면의 컴포넌트 폴더(api.ts·hook.ts)에 있다.

import type { components } from "@/api/schema";

export type ExpensePatternData = components["schemas"]["MonthlyPattern"];
export type ExpenseDailyItemsData = components["schemas"]["DailyItems"];
export type DiscardedItemsData = components["schemas"]["DiscardedItems"];

export const expenseKeys = {
  all: ["expenses"] as const,
  patterns: () => [...expenseKeys.all, "pattern"] as const,
  pattern: (month: string) => [...expenseKeys.patterns(), month] as const,
  dailyItemsAll: () => [...expenseKeys.all, "daily-items"] as const,
  dailyItems: (date: string) => [...expenseKeys.dailyItemsAll(), date] as const,
  /** month가 없으면 서버가 이번 달(KST)로 본다 */
  discardedItems: (month?: string) =>
    [...expenseKeys.all, "discarded-items", month ?? null] as const,
};
