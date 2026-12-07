"use client";

import { useId, useState } from "react";

import { zodResolver } from "@hookform/resolvers/zod";
import { useForm, useWatch } from "react-hook-form";

import { BottomSheet } from "@/components/BottomSheet/BottomSheet";
import { Button } from "@/components/Button/Button";
import { Chip } from "@/components/Chip/Chip";
import { TextField } from "@/components/TextField/TextField";
import { formatAmount, FRIDGE_UNITS, type FridgeUnit, toShownAmount } from "@/lib/ingredients";

import { type AmountForm, amountSchemaWithMax, toAmountInput } from "./amount-input";

import styles from "./IngredientAmountSheet.module.css";

type IngredientAmountSheetProps = {
  /** 시트에 미리 넣을 수량. 0이면 빈 칸 */
  defaultAmount: number;
  /** 지금 단위. 서버가 재료명으로 정한 단위이거나, 앞서 이 시트에서 고른 단위 */
  unit: FridgeUnit;
  /**
   * true면 입력칸 위에 단위 칩 9개를 보이고 고르게 한다. 사전에 없어 기본값 개로 정한 재료(unitSource=DEFAULT)를
   * 처음 넣는 화면(냉장고 재료 추가 p2.2, 영수증 재료 수정·추가 p3.3.1·p3.3.2)만 켠다(#642).
   * false면 칩 줄 없이 지금 단위로만 받는다(피그마 "필터링 돼서 칩 선택 안 돼야 할 때" 6502:11150, 냉장고 재료 수정 6450:8988)
   */
  unitChoice?: boolean;
  /** receipt=영수증 재료 수정·추가: g·kg·ml·L이면 구매한 총 무게·용량을 쓰라는 안내를 먼저 보인다(#608) */
  variant?: "fridge" | "receipt";
  /** 수량 상한. 사용·폐기 기록이 있는 재료 수정(p2.1)은 지금 남은 양까지만 받는다(#609). 없으면 AMOUNT_MAX */
  max?: number;
  onClose: () => void;
  /** 쓴 수량과 단위(칩을 고르지 않았으면 처음 단위 그대로) */
  onConfirm: (amount: number, unit: FridgeUnit) => void;
};

const UNIT_CODES = Object.keys(FRIDGE_UNITS) as FridgeUnit[];

/** 입력칸 아래 "•" 안내(피그마 p2.1-재료 수정-수량 변경 6450:8988, p3.3.1-재료 수정-바텀 시트 6367:5317) */
const AMOUNT_NOTE = "재료 무게는 포장 단위가 아닌 g, ml로 치환됩니다";

/** 영수증에서 무게·용량을 못 읽어 직접 받을 때, 서버 단위에 맞춰 구매한 전체 양을 쓰라고 알린다(#608) */
const PURCHASE_TOTAL_NOTES: Partial<Record<FridgeUnit, string>> = {
  G: "구매한 총 무게를 입력해 주세요",
  KG: "구매한 총 무게를 입력해 주세요",
  ML: "구매한 총 용량을 입력해 주세요",
  L: "구매한 총 용량을 입력해 주세요",
};

/**
 * 재료 수량 시트. 냉장고 재료 추가·수정(p2.1·p2.2, 피그마 6450:8988·6515:11426)과 영수증 재료 수정·추가
 * (p3.3.1·p3.3.2, 피그마 6338:5248·6515:11538)가 같이 쓴다. 소수점 아래 3자리까지 받는다(amount-input.ts).
 * 단위는 서버가 재료명·카테고리로 정한 사전 단위를 그대로 쓴다(#588): 같은 재료가 여러 단위로 쌓이지 않게 하고,
 * 서버도 사전 단위와 다른 confirmedUnit을 거절한다. 사전에 없어 기본값 개로 정한 재료만 처음 넣을 때 칩으로 고른다(unitChoice, #642).
 * 칩으로 단위를 바꾸면 입력칸을 비운다. 앞 단위로 쓴 숫자(3개)가 새 단위(3ml)로 저장되지 않게 하고, 서버도 구매 개수를
 * 새 단위의 수량으로 바꾸지 않는다.
 * 열 때마다 처음 값으로 시작하도록 쓰는 쪽에서 열려 있을 때만 그린다.
 */
export function IngredientAmountSheet({
  defaultAmount,
  unit,
  unitChoice = false,
  variant = "fridge",
  max,
  onClose,
  onConfirm,
}: IngredientAmountSheetProps) {
  const formId = useId();
  const notesId = useId();
  const shownAmountId = useId();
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
  const isReceipt = variant === "receipt";
  const purchaseTotalNote = isReceipt ? PURCHASE_TOTAL_NOTES[selectedUnit] : undefined;

  const pickUnit = (code: FridgeUnit) => {
    if (code === selectedUnit) return;
    setSelectedUnit(code);
    setValue("value", "");
  };
  const notes = purchaseTotalNote ? [purchaseTotalNote, AMOUNT_NOTE] : [AMOUNT_NOTE];
  // 1000 이상인 g·ml은 다른 화면에서 kg·L로 보이므로 입력칸 아래에 미리 바꿔 보인다(1500g → "= 1.5kg", 사용자 결정 12/7)
  const typedAmount = Number(value);
  const shownAmount =
    !shownError && value.trim() && toShownAmount(typedAmount, selectedUnit).unit !== selectedUnit
      ? `= ${formatAmount(typedAmount, selectedUnit)}`
      : undefined;
  const describedBy = [shownAmount && shownAmountId, notesId].filter(Boolean).join(" ");

  return (
    <BottomSheet
      isOpen
      onClose={onClose}
      title="재료 수량 수정"
      footer={
        <Button type="submit" form={formId} size="md" disabled={Boolean(error)}>
          수정
        </Button>
      }
    >
      <form
        id={formId}
        className={styles.form}
        onSubmit={handleSubmit(({ value: submitted }) =>
          onConfirm(Number(submitted), selectedUnit),
        )}
        noValidate
      >
        {unitChoice && (
          <div className={styles.units} role="group" aria-label="단위">
            {UNIT_CODES.map((code) => (
              <Chip key={code} isSelected={code === selectedUnit} onClick={() => pickUnit(code)}>
                {FRIDGE_UNITS[code].label}
              </Chip>
            ))}
          </div>
        )}
        <TextField
          {...register("value")}
          aria-label={`재료 수량, ${unitLabel}`}
          placeholder="숫자와 소수점 아래 3자리 작성"
          inputMode="decimal"
          autoComplete="off"
          clearable={false}
          unit={unitLabel}
          // 바꿔 보인 양과 "•" 안내는 입력칸 아래에 따로 그리므로 설명으로 연결한다(오류가 있으면 오류가 설명)
          {...(!shownError ? { "aria-describedby": describedBy } : {})}
          errorMessage={shownError}
          data-autofocus
        />
        {shownAmount && (
          <p id={shownAmountId} className={styles.shownAmount}>
            {shownAmount}
          </p>
        )}
        {!shownError && (
          <ul id={notesId} className={styles.notes}>
            {notes.map((note) => (
              <li key={note}>{note}</li>
            ))}
          </ul>
        )}
      </form>
    </BottomSheet>
  );
}
