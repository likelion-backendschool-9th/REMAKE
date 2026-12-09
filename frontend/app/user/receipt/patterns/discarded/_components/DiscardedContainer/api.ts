import { api, unwrap } from "@/api/client";
import type { DiscardedItemsData } from "@/api/expenses";

// 버린 식재료(DiscardedContainer)만 보내는 요청

/** 그 달 버린 식재료(API 72). 버린 날이 새것부터이고, 빈 달은 200에 빈 목록이다. month가 없으면 서버가 이번 달로 본다 */
export async function fetchDiscardedItems(month?: string): Promise<DiscardedItemsData> {
  return unwrap(
    await api.GET("/api/v1/user/expenses/discarded-items", {
      params: { query: month ? { month } : {} },
    }),
  );
}
