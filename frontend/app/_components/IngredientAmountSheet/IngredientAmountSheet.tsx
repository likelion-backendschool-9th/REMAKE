"use client";

import { useId } from "react";

import { BottomSheet } from "@/components/BottomSheet/BottomSheet";
import { Button } from "@/components/Button/Button";
import { Chip } from "@/components/Chip/Chip";
import { TextField } from "@/components/TextField/TextField";
import { AMOUNT_PLACEHOLDER } from "@/lib/amount-input";
import { FRIDGE_UNITS, type FridgeUnit } from "@/lib/ingredients";

import { type IngredientAmountSheetOptions, useIngredientAmountForm } from "./hook";

import styles from "./ingredientAmountSheet.module.css";

type IngredientAmountSheetProps = IngredientAmountSheetOptions & {
  /**
   * true면 입력칸 위에 단위 칩 9개를 보이고 고르게 한다. 사전에 없어 기본값 개로 정한 재료(unitSource=DEFAULT)를
   * 처음 넣는 화면(냉장고 재료 추가 p2.2, 영수증 재료 수정·추가 p3.3.1·p3.3.2)만 켠다(#642).
   * false면 칩 줄 없이 지금 단위로만 받는다(피그마 "필터링 돼서 칩 선택 안 돼야 할 때" 6502:11150, 냉장고 재료 수정 6450:8988)
   */
  unitChoice?: boolean;
  onClose: () => void;
};

const UNIT_CODES = Object.keys(FRIDGE_UNITS) as FridgeUnit[];

/**
 * 재료 수량 시트. 냉장고 재료 추가·수정(p2.1·p2.2, 피그마 6450:8988·6515:11426)과 영수증 재료 수정·추가
 * (p3.3.1·p3.3.2, 피그마 6338:5248·6515:11538)가 같이 쓴다. 소수점 아래 3자리까지 받는다(app/_lib/amount-input.ts).
 * 단위는 서버가 재료명·카테고리로 정한 사전 단위를 그대로 쓴다(#588): 같은 재료가 여러 단위로 쌓이지 않게 하고,
 * 서버도 사전 단위와 다른 confirmedUnit을 거절한다. 사전에 없어 기본값 개로 정한 재료만 처음 넣을 때 칩으로 고른다(unitChoice, #642).
 * 칩으로 단위를 바꾸면 입력칸을 비운다. 앞 단위로 쓴 숫자(3개)가 새 단위(3ml)로 저장되지 않게 하고, 서버도 구매 개수를
 * 새 단위의 수량으로 바꾸지 않는다.
 * 열 때마다 처음 값으로 시작하도록 쓰는 쪽에서 열려 있을 때만 그린다.
 */
export function IngredientAmountSheet({
  unitChoice = false,
  onClose,
  ...options
}: IngredientAmountSheetProps) {
  const formId = useId();
  const notesId = useId();
  const shownAmountId = useId();
  const {
    selectedUnit,
    unitLabel,
    register,
    error,
    shownError,
    notes,
    shownAmount,
    pickUnit,
    submit,
  } = useIngredientAmountForm(options);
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
      <form id={formId} className={styles.form} onSubmit={submit} noValidate>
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
          placeholder={AMOUNT_PLACEHOLDER}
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
