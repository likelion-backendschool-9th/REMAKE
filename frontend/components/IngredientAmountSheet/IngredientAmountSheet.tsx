"use client";

import { useId, useState } from "react";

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

const UNIT_CODES = Object.keys(FRIDGE_UNITS) as FridgeUnit[];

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
  /** 미리 고를 단위. 없으면 개 */
  defaultUnit: FridgeUnit | null;
  onClose: () => void;
  onConfirm: (value: { amount: number; unit: FridgeUnit }) => void;
};

/** 0보다 큰 수량을 입력칸 글자로. 정수는 소수점을 붙이지 않는다 */
function toAmountInput(amount: number): string {
  return amount > 0 ? String(amount) : "";
}

/**
 * 영수증 재료 수정·추가의 수량 시트(피그마 p3.3.1 재료 수량 수정).
 * 단위 칩 9개 중 하나와 소수점 아래 1자리 수량을 받고, "수정"으로 확정한다.
 * 열 때마다 처음 값으로 시작하도록 쓰는 쪽에서 열려 있을 때만 그린다.
 */
export function IngredientAmountSheet({
  defaultAmount,
  defaultUnit,
  onClose,
  onConfirm,
}: IngredientAmountSheetProps) {
  const formId = useId();
  const [unit, setUnit] = useState<FridgeUnit>(defaultUnit ?? "EA");
  const { register, handleSubmit, control } = useForm<AmountForm>({
    resolver: zodResolver(amountSchema),
    defaultValues: { value: toAmountInput(defaultAmount) },
  });
  const value = useWatch({ control, name: "value" }) ?? "";
  const error = amountSchema.safeParse({ value }).error?.issues[0]?.message;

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
          onConfirm({ amount: Number(submitted), unit }),
        )}
        noValidate
      >
        <div className={styles.units} role="group" aria-label="단위">
          {UNIT_CODES.map((code) => (
            <Chip
              key={code}
              variant="soft"
              className={styles.unit}
              isSelected={unit === code}
              onClick={() => setUnit(code)}
            >
              {FRIDGE_UNITS[code].label}
            </Chip>
          ))}
        </div>
        <TextField
          {...register("value")}
          aria-label={`재료 수량, ${FRIDGE_UNITS[unit].label}`}
          placeholder="숫자와 소수점 아래 1자리 작성"
          inputMode="decimal"
          autoComplete="off"
          clearable={false}
          unit={FRIDGE_UNITS[unit].label}
          errorMessage={value.trim() ? error : undefined}
          data-autofocus
        />
      </form>
    </BottomSheet>
  );
}
