import type { CartItemsData } from "@/api/cart";
import { api, unwrap } from "@/lib/api/client";

// 장바구니 화면(CartContainer)이 보내는 요청. React를 쓰지 않는 순수 함수만 둔다.
// 수량 변경(API 46)은 서버에만 남고 화면에서는 쓰지 않는다(#513).

/** API 45. 장바구니 항목 목록 */
export async function fetchCartItems(signal?: AbortSignal): Promise<CartItemsData> {
  return unwrap(await api.GET("/api/v1/user/cart-items", { signal }));
}

/** API 47. 고른 장바구니 항목을 냉장고로 옮긴다 */
export async function moveCartItemsToFridge(ids: number[]) {
  return unwrap(await api.POST("/api/v1/user/cart-items/move-to-fridge", { body: { ids } }));
}

/** API 48. 고른 장바구니 항목을 지운다 */
export async function deleteCartItems(ids: number[]): Promise<void> {
  unwrap(await api.POST("/api/v1/user/cart-items/delete", { body: { ids } }));
}
