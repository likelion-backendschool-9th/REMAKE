// 냉장고 재료 수량 입력 검사. 서버(API 15·16·18·21 @Digits(fraction = 3))·domain-rules처럼 소수점 아래 3자리까지 받는다.
// 사용 기록·요리 차감으로 남은 양이 0.985 L, 1.25 kg처럼 되므로, 그 값을 그대로 열어 확인할 수 있어야 한다(#641 리뷰).
// 재료 추가·수정 수량 시트(IngredientAmountSheet), 냉장고 사용·폐기 시트, 요리 후 뺄 양 시트가 같이 쓴다.

import { z } from "zod";

import { AMOUNT_MAX } from "@/lib/ingredient-form";

const amountValue = z
  .string()
  .trim()
  .regex(/^(?:0|[1-9]\d{0,6})(?:\.\d{1,3})?$/, "숫자와 소수점 아래 3자리까지 작성해 주세요")
  .refine((value) => Number(value) > 0, "0보다 큰 수량을 작성해 주세요")
  .refine(
    (value) => Number(value) <= AMOUNT_MAX,
    `수량은 ${AMOUNT_MAX.toLocaleString("ko-KR")}까지 작성할 수 있어요`,
  );

/** 수량 입력칸 안내 글자(피그마 입력 필드) */
export const AMOUNT_PLACEHOLDER = "숫자와 소수점 아래 3자리 작성";

export const amountSchema = z.object({ value: amountValue });

export type AmountForm = z.infer<typeof amountSchema>;

/**
 * 수량 상한이 있을 때의 검사. 사용·폐기 기록이 있는 재료는 지금 남은 양보다 늘릴 수 없다(#609, 서버도 fieldErrors.amount로 거절).
 * maxLabel은 오류 문구에 보일 단위 붙은 상한(예: "0.985L")
 */
export function amountSchemaWithMax(max: number | undefined, maxLabel: string) {
  if (max === undefined) return amountSchema;
  return z.object({
    value: amountValue.refine(
      (value) => Number(value) <= max,
      `남은 양은 ${maxLabel}까지 작성할 수 있어요`,
    ),
  });
}

/**
 * 0보다 큰 수량을 입력칸 글자로. 소수 계산 오차(0.30000000000000004)를 없애 소수점 아래 3자리로 맞추고,
 * 정수는 소수점을 붙이지 않는다. 남은 양처럼 계산된 값을 그대로 넣어도 검사를 통과한다
 */
export function toAmountInput(amount: number): string {
  const rounded = Math.round(amount * 1000) / 1000;
  return rounded > 0 ? String(rounded) : "";
}
