// 나의 소비·버린 식재료 서버 상태. 지금은 버린 식재료(API 72)만 있다. 소비 패턴(API 25·26)은 #104에서 같은 파일에 더한다.

import { useQuery } from "@tanstack/react-query";

import { api, unwrap } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";

export type DiscardedItemsData = components["schemas"]["DiscardedItems"];

export const expenseKeys = {
  all: ["expenses"] as const,
  /** month가 없으면 서버가 이번 달(KST)로 본다 */
  discardedItems: (month?: string) =>
    [...expenseKeys.all, "discarded-items", month ?? null] as const,
};

/**
 * 그 달 버린 식재료(API 72). 버린 날이 새것부터이고, 빈 달은 200에 빈 목록이다. month는 최근 6개월 안("2026-11"), 없으면 이번 달.
 * 재료를 버리면 달라지므로 화면을 열 때마다 새로 받는다(staleTime 0). 재료를 버리는 화면(냉장고)이 이 캐시를 건드리지 않아도 된다
 */
export function useDiscardedItemsQuery(options: { month?: string; enabled?: boolean }) {
  return useQuery({
    queryKey: expenseKeys.discardedItems(options.month),
    queryFn: async (): Promise<DiscardedItemsData> =>
      unwrap(
        await api.GET("/api/v1/user/expenses/discarded-items", {
          params: { query: options.month ? { month: options.month } : {} },
        }),
      ),
    staleTime: 0,
    enabled: options.enabled ?? true,
  });
}
