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
  /** 서버가 재료명으로 정한 단위. 시트에서는 바꾸지 않는다(#588) */
  unit: FridgeUnit;
  /**
   * fridge=냉장고 재료 추가·수정(p2.1·p2.2). receipt=영수증 재료 수정·추가(p3.3.1·p3.3.2): 입력칸 위에 단위 칩 9개를 보이고
   * (서버 단위 칩만 선택된 채 고정), g·kg·ml·L이면 구매한 총 무게·용량을 쓰라는 안내를 먼저 보인다(#608)
   */
  variant?: "fridge" | "receipt";
  onClose: () => void;
  onConfirm: (amount: number) => void;
};

const UNIT_CODES = Object.keys(FRIDGE_UNITS) as FridgeUnit[];

/** 0보다 큰 수량을 입력칸 글자로. 정수는 소수점을 붙이지 않는다 */
function toAmountInput(amount: number): string {
  return amount > 0 ? String(amount) : "";
}

/** 입력칸 아래 "•" 안내(피그마 p2.1-재료 수정-수량 변경 6450:8988, p3.3.1-재료 수정-바텀 시트 6367:5317) */
const AMOUNT_NOTE = "재료 무게는 포장 단위가 아닌 g, ml로 치환 됩니다";

/** 영수증에서 무게·용량을 못 읽어 직접 받을 때, 서버 단위에 맞춰 구매한 전체 양을 쓰라고 알린다(#608) */
const PURCHASE_TOTAL_NOTES: Partial<Record<FridgeUnit, string>> = {
  G: "구매한 총 무게를 입력해 주세요",
  KG: "구매한 총 무게를 입력해 주세요",
  ML: "구매한 총 용량을 입력해 주세요",
  L: "구매한 총 용량을 입력해 주세요",
};

/**
 * 재료 수량 시트. 냉장고 재료 추가·수정(p2.1·p2.2, 피그마 6450:8988)과 영수증 재료 수정·추가(p3.3.1·p3.3.2,
 * 피그마 6338:5248)가 같이 쓴다. 영수증은 입력칸 위에 단위 칩이 있다(variant="receipt").
 * 소수점 아래 1자리 수량만 받는다. 단위는 서버가 재료명·카테고리로 정한 사전 단위를 그대로 쓴다(#588):
 * 같은 재료가 여러 단위로 쌓이지 않게 하고, 영수증 등록도 이 단위와 다른 confirmedUnit을 거절한다(ReceiptQuantity).
 * 사전에 없어 기본값 개로 정해진 재료만 칩으로 고칠 수 있게 할 예정이다(#588, 서버가 기본값 여부를 알려 줘야 함).
 * 열 때마다 처음 값으로 시작하도록 쓰는 쪽에서 열려 있을 때만 그린다.
 */
export function IngredientAmountSheet({
  defaultAmount,
  unit,
  variant = "fridge",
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
  const isReceipt = variant === "receipt";
  const purchaseTotalNote = isReceipt ? PURCHASE_TOTAL_NOTES[unit] : undefined;
  const notes = purchaseTotalNote ? [purchaseTotalNote, AMOUNT_NOTE] : [AMOUNT_NOTE];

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
        {isReceipt && (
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
            {notes.map((note) => (
              <li key={note}>{note}</li>
            ))}
          </ul>
        )}
      </form>
    </BottomSheet>
  );
}
