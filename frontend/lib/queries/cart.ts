// 장바구니 공용 쿼리 키(API 45~48).
// 내 레시피 저장(API 34)·공유 저장(API 53)·식단 교체(API 42) 등으로 장바구니 항목이 추가될 때
// 장바구니 화면과 같은 키를 무효화할 수 있도록 공용 모듈에 둔다.

export const cartKeys = {
  all: ["cart"] as const,
  items: () => ["cart", "items"] as const,
};
