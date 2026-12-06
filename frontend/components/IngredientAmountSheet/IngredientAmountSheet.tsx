"use client";

import { useId } from "react";

import { zodResolver } from "@hookform/resolvers/zod";
import { useForm, useWatch } from "react-hook-form";
import { z } from "zod";

import { BottomSheet } from "@/components/BottomSheet/BottomSheet";
import { Button } from "@/components/Button/Button";
import { Chip } from "@/components/Chip/Chip";
import { TextField } from "@/components/TextField/TextField";
import { AMOUNT_MAX } from "@/lib/ingredient-form";
import { FRIDGE_UNITS, type FridgeUnit } from "@/lib/ingredients";

import styles from "./IngredientAmountSheet.module.css";

const amountSchema = z.object({
  value: z
    .string()
    .trim()
    .regex(/^(?:0|[1-9]\d{0,6})(?:\.\d)?$/, "숫자와 소수점 아래 1자리까지 작성해 주세요")
    .refine((value) => Number(value) > 0, "0보다 큰 수량을 작성해 주세요")
    .refine(
      (value) => Number(value) <= AMOUNT_MAX,
      `수량은 ${AMOUNT_MAX.toLocaleString("ko-KR")}까지 작성할 수 있어요`,
    ),
});

type AmountForm = z.infer<typeof amountSchema>;

type IngredientAmountSheetProps = {
  /** 시트에 미리 넣을 수량. 0이면 빈 칸 */
  defaultAmount: number;
  /** 서버가 재료명으로 정한 단위. 시트에서는 바꾸지 않는다(#588 전까지) */
  unit: FridgeUnit;
  /**
   * 입력칸 위에 단위 칩 9개를 보인다(영수증 p3.3.1·p3.3.2, 피그마 6338:5248). 서버 단위 칩만 선택된 채이고 나머지는 고를 수 없다
   */
  showUnitChips?: boolean;
  onClose: () => void;
  onConfirm: (amount: number) => void;
};

const UNIT_CODES = Object.keys(FRIDGE_UNITS) as FridgeUnit[];

/** 0보다 큰 수량을 입력칸 글자로. 정수는 소수점을 붙이지 않는다 */
function toAmountInput(amount: number): string {
  return amount > 0 ? String(amount) : "";
}

/** 입력칸 아래 "•" 안내(피그마 p2.1-재료 수정-수량 변경 6450:8988, p3.3.1-재료 수정-바텀 시트 6367:5317) */
const AMOUNT_NOTES = ["재료 무게는 포장 단위가 아닌 g, ml로 치환 됩니다"] as const;

/**
 * 재료 수량 시트. 냉장고 재료 추가·수정(p2.1·p2.2, 피그마 6450:8988)과 영수증 재료 수정·추가(p3.3.1·p3.3.2,
 * 피그마 6338:5248)가 같이 쓴다. 영수증은 입력칸 위에 단위 칩이 있다(showUnitChips).
 * 소수점 아래 1자리 수량만 받는다. 단위는 서버가 재료명·카테고리로 정한 사전 단위를 그대로 쓴다:
 * 영수증 등록은 이 단위와 다른 confirmedUnit을 거절하므로(ReceiptQuantity, #588 전까지) 칩으로 바꾸지 않는다.
 * 열 때마다 처음 값으로 시작하도록 쓰는 쪽에서 열려 있을 때만 그린다.
 */
export function IngredientAmountSheet({
  defaultAmount,
  unit,
  showUnitChips = false,
  onClose,
  onConfirm,
}: IngredientAmountSheetProps) {
  const formId = useId();
  const notesId = useId();
  const unitLabel = FRIDGE_UNITS[unit].label;
  const { register, handleSubmit, control } = useForm<AmountForm>({
    resolver: zodResolver(amountSchema),
    defaultValues: { value: toAmountInput(defaultAmount) },
  });
  const value = useWatch({ control, name: "value" }) ?? "";
  const error = amountSchema.safeParse({ value }).error?.issues[0]?.message;
  const shownError = value.trim() ? error : undefined;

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
        onSubmit={handleSubmit(({ value: submitted }) => onConfirm(Number(submitted)))}
        noValidate
      >
        {showUnitChips && (
          <div className={styles.units} role="group" aria-label="단위">
            {UNIT_CODES.map((code) => (
              <Chip
                key={code}
                variant="soft"
                className={styles.unit}
                isSelected={code === unit}
                disabled={code !== unit}
              >
                {FRIDGE_UNITS[code].label}
              </Chip>
            ))}
          </div>
        )}
        <TextField
          {...register("value")}
          aria-label={`재료 수량, ${unitLabel}`}
          placeholder="숫자와 소수점 아래 1자리 작성"
          inputMode="decimal"
          autoComplete="off"
          clearable={false}
          unit={unitLabel}
          // "•" 안내는 입력칸 아래 목록으로 따로 그리므로 설명으로 연결한다(오류가 있으면 오류가 설명)
          {...(!shownError ? { "aria-describedby": notesId } : {})}
          errorMessage={shownError}
          data-autofocus
        />
        {!shownError && (
          <ul id={notesId} className={styles.notes}>
            {AMOUNT_NOTES.map((note) => (
              <li key={note}>{note}</li>
            ))}
          </ul>
        )}
      </form>
    </BottomSheet>
  );
}
