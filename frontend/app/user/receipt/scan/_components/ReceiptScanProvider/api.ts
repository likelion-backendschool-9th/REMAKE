import { api, createApiFetch, TIMEOUT_MS, unwrap } from "@/api/client";

import type { ReceiptCapture } from "../../_lib/capture";
import {
  type ReceiptRegistration,
  receiptRegistrationBody,
  type ReceiptRegistrationResult,
} from "../../_lib/registration";
import type { ReceiptScanResponse } from "../../_lib/scan";

// 영수증 스캔 흐름(ReceiptScanProvider)만 보내는 요청

const ocrFetch = createApiFetch(TIMEOUT_MS.ocr);

/** 영수증 OCR(API 20). 사진을 multipart로 보낸다. 시간 제한은 OCR용으로 길게 둔다 */
export async function scanReceipt(image: ReceiptCapture["image"]): Promise<ReceiptScanResponse> {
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
}

/** 영수증 등록(API 21). 사진과 고친 품목(payload)을 multipart로 한 번에 보낸다 */
export async function registerReceipt(
  registration: ReceiptRegistration,
): Promise<ReceiptRegistrationResult> {
  return unwrap(
    await api.POST("/api/v1/user/receipts", {
      body: { image: registration.image.name, payload: registration.payload },
      bodySerializer: () => receiptRegistrationBody(registration),
    }),
  );
}
