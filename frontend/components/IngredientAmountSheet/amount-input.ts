// 재료 수량 시트 입력 검사. 서버(API 15·16·21 @Digits(fraction = 3))·domain-rules처럼 소수점 아래 3자리까지 받는다.
// 사용 기록·요리 차감으로 남은 양이 0.985 L, 1.25 kg처럼 되므로, 그 값을 그대로 열어 확인할 수 있어야 한다(#641 리뷰).

import { z } from "zod";

import { AMOUNT_MAX } from "@/lib/ingredient-form";

export const amountSchema = z.object({
  value: z
    .string()
    .trim()
    .regex(/^(?:0|[1-9]\d{0,6})(?:\.\d{1,3})?$/, "숫자와 소수점 아래 3자리까지 작성해 주세요")
    .refine((value) => Number(value) > 0, "0보다 큰 수량을 작성해 주세요")
    .refine(
      (value) => Number(value) <= AMOUNT_MAX,
      `수량은 ${AMOUNT_MAX.toLocaleString("ko-KR")}까지 작성할 수 있어요`,
    ),
});

export type AmountForm = z.infer<typeof amountSchema>;

/** 0보다 큰 수량을 입력칸 글자로. 정수는 소수점을 붙이지 않는다 */
export function toAmountInput(amount: number): string {
  return amount > 0 ? String(amount) : "";
}
