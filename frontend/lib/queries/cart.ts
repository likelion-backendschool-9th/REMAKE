import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { api, isApiError, unwrap } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";

import { ingredientKeys } from "./ingredients";

export type CartItemsData = components["schemas"]["CartItemsResponse"];

// 장바구니 공용 쿼리 키(API 45~48).
// 내 레시피 저장(API 34)·공유 저장(API 53)·식단 교체(API 42) 등으로 장바구니 항목이 추가될 때
// 장바구니 화면과 같은 키를 무효화할 수 있도록 공용 모듈에 둔다.

export const cartKeys = {
  all: ["cart"] as const,
  items: () => ["cart", "items"] as const,
};

/** 레시피 저장·공유 저장·식단표와 같은 키로 최신 목록을 받는다. */
export function useCartItemsQuery(options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: cartKeys.items(),
    queryFn: async ({ signal }): Promise<CartItemsData> =>
      unwrap(await api.GET("/api/v1/user/cart-items", { signal })),
    enabled: options?.enabled ?? true,
  });
}

/** API 46~48. 성공한 행만 캐시에 반영한 뒤 목록을 다시 받는다. */
export function useCartMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (
      action:
        { type: "amount"; id: number; amount: number } | { type: "delete" | "move"; ids: number[] },
    ) => {
      if (action.type === "amount") {
        const result = unwrap(
          await api.PATCH("/api/v1/user/cart-items/{id}", {
            params: { path: { id: action.id } },
            body: { amount: action.amount },
          }),
        );
        return { type: "amount" as const, result };
      }
      if (action.type === "move") {
        return {
          type: "move" as const,
          result: unwrap(
            await api.POST("/api/v1/user/cart-items/move-to-fridge", { body: { ids: action.ids } }),
          ),
        };
      }
      unwrap(await api.POST("/api/v1/user/cart-items/delete", { body: { ids: action.ids } }));
      return { type: "delete" as const };
    },
    onSuccess: async (data, action) => {
      // 변경 전 시작한 조회가 성공 결과를 덮어쓰지 않도록 취소한다.
      await queryClient.cancelQueries({ queryKey: cartKeys.items() });
      queryClient.setQueryData<CartItemsData>(cartKeys.items(), (prev) =>
        prev
          ? {
              ...prev,
              items:
                action.type === "amount" && data.type === "amount"
                  ? prev.items.map((item) =>
                      item.id === data.result.id ? { ...item, ...data.result } : item,
                    )
                  : action.type !== "amount"
                    ? prev.items.filter((item) => !action.ids.includes(item.id))
                    : prev.items,
            }
          : prev,
      );
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: cartKeys.all }),
        ...(action.type === "move"
          ? [
              queryClient.invalidateQueries({ queryKey: ingredientKeys.lists() }),
              queryClient.invalidateQueries({ queryKey: ingredientKeys.summary() }),
            ]
          : []),
      ]);
    },
    onError: (error) => {
      if (isApiError(error) && error.code === "CART_ITEM_NOT_FOUND") {
        void queryClient.invalidateQueries({ queryKey: cartKeys.all });
      }
    },
  });
}
