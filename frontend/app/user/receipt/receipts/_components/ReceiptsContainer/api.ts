import { api, unwrap } from "@/api/client";
import type { MonthlyReceiptsData } from "@/api/receipts";

// 영수증 목록(ReceiptsContainer)만 보내는 요청

/** 그 달 영수증(API 22). month는 "2026-11", 지난 6개월 안의 달만 받을 수 있다. 주차 묶음·월 합계·평균 차이는 서버가 계산한다 */
export async function fetchReceiptMonth(month: string): Promise<MonthlyReceiptsData> {
  return unwrap(await api.GET("/api/v1/user/receipts", { params: { query: { month } } }));
}
