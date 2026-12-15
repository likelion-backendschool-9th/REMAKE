import { useState } from "react";

import { zodResolver } from "@hookform/resolvers/zod";
import { useForm, useWatch } from "react-hook-form";

import { type AmountForm, amountSchemaWithMax, toAmountInput } from "@/lib/amount-input";
import { formatAmountConversion, FRIDGE_UNITS, type FridgeUnit } from "@/lib/ingredients";

/** 입력칸 아래 "•" 안내(피그마 p2.1-재료 수정-수량 변경 6450:8988, p3.3.1-재료 수정-바텀 시트 6367:5317) */
const AMOUNT_NOTE = "재료 무게는 포장 단위가 아닌 g, ml로 치환돼요";

/** 영수증에서 무게·용량을 못 읽어 직접 받을 때, 서버 단위에 맞춰 구매한 전체 양을 쓰라고 알린다(#608) */
const PURCHASE_TOTAL_NOTES: Partial<Record<FridgeUnit, string>> = {
  G: "구매한 총 무게를 입력해 주세요",
  KG: "구매한 총 무게를 입력해 주세요",
  ML: "구매한 총 용량을 입력해 주세요",
  L: "구매한 총 용량을 입력해 주세요",
};

export type IngredientAmountSheetOptions = {
  /** 시트에 미리 넣을 수량. 0이면 빈 칸 */
  defaultAmount: number;
  /** 지금 단위. 서버가 재료명으로 정한 단위이거나, 앞서 이 시트에서 고른 단위 */
  unit: FridgeUnit;
  /** receipt=영수증 재료 수정·추가: g·kg·ml·L이면 구매한 총 무게·용량을 쓰라는 안내를 먼저 보인다(#608) */
  variant?: "fridge" | "receipt";
  /** 수량 상한. 사용·폐기 기록이 있는 재료 수정(p2.1)은 지금 남은 양까지만 받는다(#609). 없으면 AMOUNT_MAX */
  max?: number;
  /** 쓴 수량과 단위(칩을 고르지 않았으면 처음 단위 그대로) */
  onConfirm: (amount: number, unit: FridgeUnit) => void;
};

/**
 * 수량 입력 폼. 고른 단위, 오류 문구, "•" 안내, 1000 이상 g·ml의 kg·L 환산 문구를 정한다.
 * 칩으로 단위를 바꾸면 입력칸을 비운다(앞 단위로 쓴 숫자가 새 단위로 저장되지 않게).
 */
export function useIngredientAmountForm({
  defaultAmount,
  unit,
  variant = "fridge",
  max,
  onConfirm,
}: IngredientAmountSheetOptions) {
  const [selectedUnit, setSelectedUnit] = useState(unit);
  const unitLabel = FRIDGE_UNITS[selectedUnit].label;
  // 상한은 시트가 열려 있는 동안 바뀌지 않는다(상한이 있는 냉장고 재료 수정은 단위 칩이 없음).
  // 오류 문구의 상한은 입력칸과 같은 단위로 쓴다(1500g을 받는 칸에 "1.5kg까지"라고 하지 않게)
  const [schema] = useState(() =>
    amountSchemaWithMax(max, max === undefined ? "" : `${max}${FRIDGE_UNITS[unit].label}`),
  );
  const { register, handleSubmit, control, setValue } = useForm<AmountForm>({
    resolver: zodResolver(schema),
    defaultValues: { value: toAmountInput(defaultAmount) },
  });
  const value = useWatch({ control, name: "value" }) ?? "";
  const error = schema.safeParse({ value }).error?.issues[0]?.message;
  const shownError = value.trim() ? error : undefined;
  const purchaseTotalNote = variant === "receipt" ? PURCHASE_TOTAL_NOTES[selectedUnit] : undefined;

  const pickUnit = (code: FridgeUnit) => {
    if (code === selectedUnit) return;
    setSelectedUnit(code);
    setValue("value", "");
  };
  const notes = purchaseTotalNote ? [purchaseTotalNote, AMOUNT_NOTE] : [AMOUNT_NOTE];
  // 1000 이상인 g·ml은 다른 화면에서 kg·L로 보이므로 입력칸 아래에 미리 바꿔 보인다(1500g → "= 1.5kg", 사용자 결정 12/7)
  const shownAmount = shownError ? undefined : formatAmountConversion(value, selectedUnit);

  const submit = handleSubmit(({ value: submitted }) => onConfirm(Number(submitted), selectedUnit));

  return {
    selectedUnit,
    unitLabel,
    register,
    error,
    shownError,
    notes,
    shownAmount,
    pickUnit,
    submit,
  };
}
