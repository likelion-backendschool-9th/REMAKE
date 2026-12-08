"use client";

import { useState } from "react";

import { zodResolver } from "@hookform/resolvers/zod";
import { useForm, useWatch } from "react-hook-form";

import { Button } from "@/components/Button/Button";
import { InputSheet } from "@/components/InputSheet/InputSheet";
import { TextField } from "@/components/TextField/TextField";
import {
  AMOUNT_PLACEHOLDER,
  type AmountForm,
  amountSchemaWithMax,
  toAmountInput,
} from "@/lib/amount-input";
import { formatAmount, FRIDGE_UNITS } from "@/lib/ingredients";

import type { CookItem } from "../../_lib/cook";

import styles from "./CookAmountSheet.module.css";

type CookAmountSheetProps = {
  /** 양을 고칠 재료. 없으면 닫힘 */
  item: CookItem | null;
  /** 지금 뺄 양(사용자가 고친 양이 있으면 그 값). null이면 아직 모름(단위 종류가 달라 서버가 못 정함) */
  amount: number | null;
  onClose: () => void;
  /** 확인: 고른 뺄 양. 시트 닫기는 쓰는 쪽에서 한다 */
  onConfirm: (amount: number) => void;
};

/**
 * 피그마 p4.1.1.2-레시피 사용 후 재료 차감-사용 재료 수량 수정(입력 시트, 6553:8023).
 * 재료명 제목, "남은 수량"(냉장고에 지금 남은 양), 뺄 양 입력칸(소수점 아래 3자리, 재료 단위), 수정.
 * 뺄 양은 0보다 크고 냉장고에 남은 양(remainingAmount)까지(API 32는 0 이하를 받지 않음).
 * 지금 뺄 양을 미리 넣어 열고, 모르면(null) 빈 칸으로 연다.
 */
export function CookAmountSheet({ item, amount, onClose, onConfirm }: CookAmountSheetProps) {
  return (
    <InputSheet isOpen={item !== null} onClose={onClose} title={item?.name ?? ""}>
      {/* 열 때마다 지금 값으로 되돌리려고 재료가 있을 때만 그린다 */}
      {item && (
        <CookAmountForm key={item.ingredientId} item={item} amount={amount} onConfirm={onConfirm} />
      )}
    </InputSheet>
  );
}

function CookAmountForm({
  item,
  amount,
  onConfirm,
}: {
  item: CookItem;
  amount: number | null;
  onConfirm: (amount: number) => void;
}) {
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

  return (
    <form
      className={styles.form}
      onSubmit={handleSubmit(({ value: submitted }) => onConfirm(Number(submitted)))}
      noValidate
    >
      <div className={styles.field}>
        <p className={styles.remaining}>남은 수량 {remaining}</p>
        <TextField
          {...register("value")}
          aria-label={`뺄 수량, ${unitLabel}`}
          placeholder={AMOUNT_PLACEHOLDER}
          inputMode="decimal"
          autoComplete="off"
          clearable={false}
          unit={unitLabel}
          errorMessage={shownError}
          // 채워 연 뺄 양을 전체 선택해 바로 덮어쓰게 한다
          data-autofocus="select"
        />
      </div>
      <Button type="submit" size="md" disabled={Boolean(error)}>
        수정
      </Button>
    </form>
  );
}
