"use client";

import { useMutation } from "@tanstack/react-query";

import { api, createApiFetch, TIMEOUT_MS, unwrap } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";
import { track } from "@/lib/events";

import type { ReceiptCapture } from "./capture";

export type ReceiptScanResponse = components["schemas"]["ScanResponse"];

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
