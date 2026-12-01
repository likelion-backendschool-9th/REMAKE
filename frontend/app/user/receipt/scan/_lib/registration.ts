import { isApiError } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";

import type { toReceiptPayload } from "./scan";

export type ReceiptRegistration = {
  image: File;
  payload: NonNullable<ReturnType<typeof toReceiptPayload>>;
};
export type ReceiptRegistrationResult = components["schemas"]["ReceiptCreateResponse"];

/** 사진과 payload는 별도 multipart 파트로 전송한다. JSON 파트는 application/json을 사용한다. */
export function receiptRegistrationBody({ image, payload }: ReceiptRegistration): FormData {
  const body = new FormData();
  body.set("image", image);
  body.set("payload", new Blob([JSON.stringify(payload)], { type: "application/json" }));
  return body;
}

/** 품목 오류의 번호는 최종 편집 배열 순서다. 원본 OCR 번호로 변환하지 않는다. */
export function receiptItemFieldError(error: unknown) {
  if (!isApiError(error) || error.code !== "INVALID_INPUT") return null;
  for (const field of error.fieldErrors) {
    const match =
      /^items\[(\d+)\]\.(amount|confirmedUnit|packageUnit|unitsPerPackage|purchaseQuantity|volume(?:\.(?:amount|unit|scope))?)$/.exec(
        field.field,
      );
    if (match) return { index: Number(match[1]), field: match[2] };
  }
  return null;
}

export function receiptRegisteredMessage(result: ReceiptRegistrationResult): string {
  const ingredientMessage =
    result.ingredientCount > 0
      ? `냉장고에 식재료 ${result.ingredientCount}개를 추가했어요.`
      : "냉장고에 추가된 식재료는 없어요.";
  return `영수증을 등록했어요. ${ingredientMessage}${
    result.cartRemovedCount > 0 ? ` 장바구니 ${result.cartRemovedCount}개 항목을 정리했어요.` : ""
  }`;
}
