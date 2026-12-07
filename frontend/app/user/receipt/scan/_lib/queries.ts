"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";

import { api, createApiFetch, TIMEOUT_MS, unwrap } from "@/lib/api/client";
import { track } from "@/lib/events";
import { cartKeys } from "@/lib/queries/cart";
import { expenseKeys } from "@/lib/queries/expenses";
import { ingredientKeys } from "@/lib/queries/ingredients";
import { notificationKeys } from "@/lib/queries/notifications";
import { receiptKeys } from "@/lib/queries/receipts";
import { markTestTaskAuto } from "@/lib/test-session";

import type { ReceiptCapture } from "./capture";
import {
  type ReceiptRegistration,
  receiptRegistrationBody,
  type ReceiptRegistrationResult,
} from "./registration";
import type { ReceiptScanResponse } from "./scan";

export type { ReceiptScanResponse } from "./scan";

const ocrFetch = createApiFetch(TIMEOUT_MS.ocr);

export function useReceiptScanMutation() {
  return useMutation({
    mutationKey: ["receipt-scan"],
    retry: 0,
    // 오프라인에서도 큐에 멈춰 있지 않고 공통 NETWORK_OFFLINE 오류로 안내한다.
    networkMode: "always",
    // 영수증 사진과 결과를 화면 이탈 뒤 서버 데이터 캐시에 오래 남기지 않는다.
    gcTime: 0,
    mutationFn: async ({ image, scanMethod }: ReceiptCapture): Promise<ReceiptScanResponse> => {
      track("receipt_scan_started", { scan_method: scanMethod });
      return unwrap(
        await api.POST("/api/v1/user/receipts/scan", {
          // 생성 타입의 binary 필드는 string이다. serializer에서 원본 File을 넣는다.
          body: { image: image.name },
          bodySerializer: () => {
            const body = new FormData();
            body.set("image", image);
            return body;
          },
          fetch: ocrFetch,
        }),
      );
    },
  });
}

/** 최종 등록은 한 번만 전송한다. 실패 시 OCR·편집 상태와 서버 캐시는 유지한다. */
export function useReceiptRegistrationMutation(
  onCommitted: (registration: ReceiptRegistration) => void,
) {
  const client = useQueryClient();
  return useMutation({
    mutationKey: ["receipt-registration"],
    retry: 0,
    networkMode: "always",
    gcTime: 0,
    mutationFn: async (registration: ReceiptRegistration): Promise<ReceiptRegistrationResult> =>
      unwrap(
        await api.POST("/api/v1/user/receipts", {
          body: { image: registration.image.name, payload: registration.payload },
          bodySerializer: () => receiptRegistrationBody(registration),
        }),
      ),
    onSuccess: async (result, registration) => {
      // 캐시를 갱신하는 동안 화면을 닫아도 저장된 영수증을 E76으로 기록하지 않는다.
      onCommitted(registration);
      // 사용성 테스트(#453): 재료가 냉장고에 들어가면 영수증 과제를 자동 체크한다. 테스트 중이 아니면 아무 일도 하지 않는다
      if (result.ingredientCount > 0) markTestTaskAuto("receipt");
      await Promise.allSettled([
        client.invalidateQueries({ queryKey: receiptKeys.lists() }),
        client.invalidateQueries({ queryKey: receiptKeys.detail(result.receiptId) }),
        client.invalidateQueries({ queryKey: ingredientKeys.lists() }),
        client.invalidateQueries({ queryKey: ingredientKeys.summary() }),
        client.invalidateQueries({ queryKey: ingredientKeys.details() }),
        client.invalidateQueries({ queryKey: expenseKeys.all }),
        client.invalidateQueries({ queryKey: cartKeys.all }),
        // 임박 재료는 등록 직후 임박 알림이 생긴다(#621)
        client.invalidateQueries({ queryKey: notificationKeys.summary() }),
      ]);
    },
  });
}
