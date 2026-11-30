// 소비(나의 소비) 서버 상태(API 25 월별 소비 패턴, API 26 일별 품목). 버린 식재료 목록(API 72)은 #185가 같은 키 아래에 붙인다.
// 값은 영수증 품목 + 가격이 있는 직접 등록 재료의 합이라, 이 값이 바뀔 수 있는 요청(영수증 삭제·등록, 가격 있는 재료 추가,
// 재료 폐기)이 성공하면 expenseKeys.all을 무효화한다. 달·날이 바뀌면 키가 달라 이전 값이 새 달·날에 섞이지 않는다.

import { useQuery } from "@tanstack/react-query";

import { api, unwrap } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";

export type ExpensePatternData = components["schemas"]["MonthlyPattern"];
export type ExpenseDailyItemsData = components["schemas"]["DailyItems"];

export const expenseKeys = {
  all: ["expenses"] as const,
  patterns: () => [...expenseKeys.all, "pattern"] as const,
  pattern: (month: string) => [...expenseKeys.patterns(), month] as const,
  dailyItemsAll: () => [...expenseKeys.all, "daily-items"] as const,
  dailyItems: (date: string) => [...expenseKeys.dailyItemsAll(), date] as const,
};

type QueryOptions = { enabled?: boolean };

/** 그 달 소비(API 25). month는 "2026-11", 지난 6개월 안의 달만 받을 수 있다. 합계·평균 차이·버린 식비·카테고리 비율·일별 합계는 서버 값이다 */
export function useExpensePatternQuery(month: string, options?: QueryOptions) {
  return useQuery({
    queryKey: expenseKeys.pattern(month),
    queryFn: async (): Promise<ExpensePatternData> =>
      unwrap(await api.GET("/api/v1/user/expenses/patterns", { params: { query: { month } } })),
    enabled: options?.enabled ?? true,
  });
}

/** 그 날 소비 품목(API 26). date는 "2026-11-20" */
export function useExpenseDailyItemsQuery(date: string, options?: QueryOptions) {
  return useQuery({
    queryKey: expenseKeys.dailyItems(date),
    queryFn: async (): Promise<ExpenseDailyItemsData> =>
      unwrap(await api.GET("/api/v1/user/expenses/daily-items", { params: { query: { date } } })),
    enabled: options?.enabled ?? true,
  });
}
