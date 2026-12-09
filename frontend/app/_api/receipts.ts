// 영수증 타입과 쿼리 키(API 22 목록, 23 상세, 24 삭제). 등록(API 21)·OCR(API 20)은 영수증 스캔 화면이 따로 다룬다.
// 영수증 화면(app/user/receipt/receipts)이 쓰고, 영수증 등록도 같은 키로 목록을 무효화한다.
// 월이 바뀌면 키가 달라 이전 달 값이 새 달에 섞이지 않는다(placeholderData를 쓰지 않음).
// 요청 함수와 쿼리 훅은 목록·상세 화면의 컴포넌트 폴더(api.ts·hook.ts)에 있다.

import type { components } from "@/api/schema";

export type MonthlyReceiptsData = components["schemas"]["MonthlyReceipts"];
export type ReceiptDetailData = components["schemas"]["ReceiptDetailResponse"];

export const receiptKeys = {
  all: ["receipts"] as const,
  lists: () => [...receiptKeys.all, "list"] as const,
  list: (month: string) => [...receiptKeys.lists(), month] as const,
  details: () => [...receiptKeys.all, "detail"] as const,
  detail: (id: number) => [...receiptKeys.details(), id] as const,
};
