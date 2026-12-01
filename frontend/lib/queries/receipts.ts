// 영수증 서버 상태(API 22 목록, 23 상세, 24 삭제). 등록(API 21)·OCR(API 20)은 영수증 스캔 화면이 따로 다룬다.
// 영수증 화면(app/user/receipt/receipts)이 쓰고, 삭제는 소비 패턴(나의 소비) 캐시에도 영향을 주어 여기서 같이 무효화한다.
// 월이 바뀌면 키가 달라 이전 달 값이 새 달에 섞이지 않는다(placeholderData를 쓰지 않음). 삭제는 냉장고 재료 캐시를 건드리지 않는다.

import { type QueryClient, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { api, unwrap } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";

export type MonthlyReceiptsData = components["schemas"]["MonthlyReceipts"];
export type ReceiptDetailData = components["schemas"]["ReceiptDetailResponse"];

export const receiptKeys = {
  all: ["receipts"] as const,
  lists: () => [...receiptKeys.all, "list"] as const,
  list: (month: string) => [...receiptKeys.lists(), month] as const,
  details: () => [...receiptKeys.all, "detail"] as const,
  detail: (id: number) => [...receiptKeys.details(), id] as const,
};

/**
 * 소비 패턴(나의 소비, API 25·26·72) 캐시의 공통 키 앞부분. 영수증을 지우면 식비와 소비 패턴에서도 빠지므로 같이 다시 받게 한다.
 * TODO: 소비 패턴 API를 붙이는 쪽(#104)이 같은 키 앞부분(["expenses"])으로 쿼리 키를 만든다
 */
const EXPENSES_KEY = ["expenses"] as const;

type QueryOptions = { enabled?: boolean };

/** 그 달 영수증(API 22). month는 "2026-11", 지난 6개월 안의 달만 받을 수 있다. 주차 묶음·월 합계·평균 차이는 서버가 계산한다 */
export function useReceiptMonthQuery(month: string, options?: QueryOptions) {
  return useQuery({
    queryKey: receiptKeys.list(month),
    queryFn: async (): Promise<MonthlyReceiptsData> =>
      unwrap(await api.GET("/api/v1/user/receipts", { params: { query: { month } } })),
    enabled: options?.enabled ?? true,
  });
}

/** 영수증 하나(API 23). 원본 사진 주소(imageUrl)는 로그인 쿠키가 필요한 API 주소다 */
export function useReceiptQuery(id: number, options?: QueryOptions) {
  return useQuery({
    queryKey: receiptKeys.detail(id),
    queryFn: async (): Promise<ReceiptDetailData> =>
      unwrap(await api.GET("/api/v1/user/receipts/{id}", { params: { path: { id } } })),
    enabled: options?.enabled ?? true,
  });
}

/** 영수증 목록(모든 달)과 소비 패턴을 다시 받게 한다. 지운 영수증의 상세는 건드리지 않는다(보고 있는 화면이 404로 바뀌지 않게) */
export function invalidateReceiptLists(queryClient: QueryClient) {
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: receiptKeys.lists() }),
    queryClient.invalidateQueries({ queryKey: EXPENSES_KEY }),
  ]);
}

/** 영수증 삭제(API 24). 영수증·품목·사진이 지워지고 식비·소비 패턴에서 빠진다. 냉장고에 들어간 재료는 남는다 */
export function useDeleteReceiptMutation(id: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (): Promise<void> => {
      unwrap(await api.DELETE("/api/v1/user/receipts/{id}", { params: { path: { id } } }));
    },
    onSuccess: () => invalidateReceiptLists(queryClient),
  });
}
