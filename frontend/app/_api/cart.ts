import type { components } from "@/lib/api/schema";

// 장바구니 공용 모듈(API 45~48).
// 내 레시피 저장(API 34)·공유 저장(API 53)·식단 교체(API 42)·영수증 등록 등으로 장바구니 항목이 바뀔 때
// 장바구니 화면과 같은 키를 무효화할 수 있도록 쿼리 키를 여기에 둔다.
// 조회·변경 요청과 쿼리 훅은 장바구니 화면만 쓰므로 CartContainer 폴더(api.ts·hook.ts)에 있다.

export type CartItemsData = components["schemas"]["CartItemsResponse"];

/**
 * 레시피 저장을 취소해 서버가 그 레시피로 담긴 장바구니 행을 지웠을 때(cartRemovedCount > 0) 띄우는 문구(#559).
 * 내 레시피 상세 삭제·생성 결과 북마크·공유 하트가 같은 문구를 쓴다.
 */
export const CART_REMOVED_TOAST = "레시피와 연결된 장바구니 재료를 삭제했어요";

export const cartKeys = {
  all: ["cart"] as const,
  items: () => ["cart", "items"] as const,
};
