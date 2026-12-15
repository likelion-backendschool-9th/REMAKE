import { api, unwrap } from "@/api/client";
import type { ExpenseDailyItemsData, ExpensePatternData } from "@/api/expenses";

// 나의 소비(PatternsContainer)만 보내는 요청

/** 그 달 소비(API 25). month는 "2026-11", 지난 6개월 안의 달만 받을 수 있다. 합계·평균 차이·버린 식비·카테고리 비율·일별 합계는 서버 값이다 */
export async function fetchExpensePattern(month: string): Promise<ExpensePatternData> {
  return unwrap(await api.GET("/api/v1/user/expenses/patterns", { params: { query: { month } } }));
}

/** 그 날 소비 품목(API 26). date는 "2026-11-20" */
export async function fetchExpenseDailyItems(date: string): Promise<ExpenseDailyItemsData> {
  return unwrap(
    await api.GET("/api/v1/user/expenses/daily-items", { params: { query: { date } } }),
  );
}
