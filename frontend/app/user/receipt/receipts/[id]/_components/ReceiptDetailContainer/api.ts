import { api, unwrap } from "@/api/client";
import type { ReceiptDetailData } from "@/api/receipts";

// 영수증 상세(ReceiptDetailContainer)만 보내는 요청

/** 영수증 하나(API 23). 원본 사진 주소(imageUrl)는 로그인 쿠키가 필요한 API 주소다 */
export async function fetchReceipt(id: number): Promise<ReceiptDetailData> {
  return unwrap(await api.GET("/api/v1/user/receipts/{id}", { params: { path: { id } } }));
}

/** 영수증 삭제(API 24). 영수증·품목·사진이 지워지고 식비·소비 패턴에서 빠진다. 냉장고에 들어간 재료는 남는다 */
export async function deleteReceipt(id: number): Promise<void> {
  unwrap(await api.DELETE("/api/v1/user/receipts/{id}", { params: { path: { id } } }));
}
