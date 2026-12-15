import { useState } from "react";

import { zodResolver } from "@hookform/resolvers/zod";
import { useForm, useWatch } from "react-hook-form";

import { type AmountForm, amountSchemaWithMax, toAmountInput } from "@/lib/amount-input";
import { formatAmount, FRIDGE_UNITS } from "@/lib/ingredients";

import type { CookItem } from "../../_lib/cook";

export type CookAmountFormOptions = {
  /** 양을 고칠 재료 */
  item: CookItem;
  /** 지금 뺄 양(사용자가 고친 양이 있으면 그 값). null이면 아직 모름(단위 종류가 달라 서버가 못 정함) */
  amount: number | null;
  /** 확인: 고른 뺄 양. 시트 닫기는 쓰는 쪽에서 한다 */
  onConfirm: (amount: number) => void;
};

/** 뺄 양 입력 검증(0보다 크고 남은 양까지)과 제출 */
export function useCookAmountForm({ item, amount, onConfirm }: CookAmountFormOptions) {
  const remaining = formatAmount(item.remainingAmount, item.unit);
  const unitLabel = FRIDGE_UNITS[item.unit].label;
  // 시트가 열린 동안 남은 양은 바뀌지 않는다(서버도 남은 양보다 많으면 INSUFFICIENT_QUANTITY로 거절).
  // 오류 문구의 상한은 입력칸 단위로 쓴다(1500g이 "1.5kg까지"로 보이지 않게). "남은 수량" 줄은 화면 표기 그대로
  const [schema] = useState(() =>
    amountSchemaWithMax(item.remainingAmount, `${toAmountInput(item.remainingAmount)}${unitLabel}`),
  );
  const { register, handleSubmit, control } = useForm<AmountForm>({
    resolver: zodResolver(schema),
    // 남은 양을 넘지 않게 연다(소수점 아래 3자리 맞춤은 toAmountInput)
    defaultValues: {
      value: amount === null ? "" : toAmountInput(Math.min(amount, item.remainingAmount)),
    },
  });
  const value = useWatch({ control, name: "value" }) ?? "";
  const error = schema.safeParse({ value }).error?.issues[0]?.message;
  const shownError = value.trim() ? error : undefined;

  const submit = handleSubmit(({ value: submitted }) => onConfirm(Number(submitted)));

  return { remaining, unitLabel, register, submit, error, shownError };
}
