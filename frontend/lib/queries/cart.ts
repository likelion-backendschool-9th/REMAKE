import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { api, isApiError, unwrap } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";

import { ingredientKeys } from "./ingredients";
import { notificationKeys } from "./notifications";

export type CartItemsData = components["schemas"]["CartItemsResponse"];

// 장바구니 공용 쿼리 키(API 45~48).
// 내 레시피 저장(API 34)·공유 저장(API 53)·식단 교체(API 42) 등으로 장바구니 항목이 추가될 때
// 장바구니 화면과 같은 키를 무효화할 수 있도록 공용 모듈에 둔다.

/**
 * 레시피 저장을 취소해 서버가 그 레시피로 담긴 장바구니 행을 지웠을 때(cartRemovedCount > 0) 띄우는 문구(#559).
 * 내 레시피 상세 삭제·생성 결과 북마크·공유 하트가 같은 문구를 쓴다.
 */
export const CART_REMOVED_TOAST = "레시피와 연결된 장바구니 재료를 삭제했어요";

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

/**
 * API 47·48(선택 삭제·냉장고로 옮기기). 성공한 행만 캐시에서 뺀 뒤 목록을 다시 받는다.
 * 수량 변경(API 46)은 서버에만 남고 화면에서는 쓰지 않는다(#513).
 */
export function useCartMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (action: { type: "delete" | "move"; ids: number[] }) => {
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
    onSuccess: async (_data, action) => {
      // 변경 전 시작한 조회가 성공 결과를 덮어쓰지 않도록 취소한다.
      await queryClient.cancelQueries({ queryKey: cartKeys.items() });
      queryClient.setQueryData<CartItemsData>(cartKeys.items(), (prev) =>
        prev
          ? {
              ...prev,
              items: prev.items.filter((item) => !action.ids.includes(item.id)),
            }
          : prev,
      );
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: cartKeys.all }),
        ...(action.type === "move"
          ? [
              queryClient.invalidateQueries({ queryKey: ingredientKeys.lists() }),
              queryClient.invalidateQueries({ queryKey: ingredientKeys.summary() }),
              // 임박 재료는 냉장고로 옮긴 직후 임박 알림이 생긴다(#621)
              queryClient.invalidateQueries({ queryKey: notificationKeys.summary() }),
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
