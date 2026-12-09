"use client";

import { useState } from "react";

import { zodResolver } from "@hookform/resolvers/zod";
import { useForm, useWatch } from "react-hook-form";

import { BottomSheet } from "@/components/BottomSheet/BottomSheet";
import { Button } from "@/components/Button/Button";
import { ExpiryLabel } from "@/components/ExpiryLabel/ExpiryLabel";
import { SegmentedControl } from "@/components/SegmentedControl/SegmentedControl";
import { TextField } from "@/components/TextField/TextField";
import { useScreen } from "@/hooks/useScreen";
import {
  AMOUNT_PLACEHOLDER,
  type AmountForm,
  amountSchemaWithMax,
  toAmountInput,
} from "@/lib/amount-input";
import { formatAmount, FRIDGE_UNITS } from "@/lib/ingredients";

import type { FridgeIngredient } from "../../_lib/fridge";

import styles from "./useIngredientSheet.module.css";

export type UseKind = "USED" | "DISCARDED";

/** 시트에서 고르는 일: 커스텀 레시피 재료에 담기(ADD) 또는 사용·폐기 */
export type SheetKind = "ADD" | UseKind;

const SHEET_OPTIONS = [
  { value: "ADD", label: "재료 추가" },
  { value: "USED", label: "사용했어요" },
  { value: "DISCARDED", label: "버렸어요" },
] as const satisfies readonly { value: SheetKind; label: string }[];

/**
 * 사용·폐기 수량 입력칸의 스크린 리더용 이름(화면에는 입력칸만 보인다, 피그마 6553:7918).
 * 재료 추가는 수량을 받지 않는다: 커스텀 레시피 생성(API 28)은 재료 id만 받는다(2026-12-05 결정)
 */
const AMOUNT_LABELS: Record<UseKind, string> = {
  USED: "사용 수량",
  DISCARDED: "버린 수량",
};

type UseIngredientSheetProps = {
  /** 고른 재료. 없으면 닫힘 */
  ingredient: FridgeIngredient | null;
  onClose: () => void;
  /** 사용·폐기 확인: 종류와 뺄 양. 결과 토스트와 시트 닫기는 쓰는 쪽에서 한다 */
  onConfirm: (kind: UseKind, amount: number) => void;
  /** 커스텀 재료에 담기. 담기·안내·시트 닫기는 쓰는 쪽에서 한다 */
  onAddToCustom: () => void;
  /** 처음 고른 일. 미리보기용, 기본 사용했어요 */
  initialKind?: SheetKind;
};

/**
 * 피그마 바텀시트/재료 사용(6553:7918). 냉장고에서 재료 행을 누르면 뜬다.
 * 재료 추가 / 사용했어요 / 버렸어요. 사용·폐기는 남은 양 전부를 채운 입력칸에서 뺄 양을 고쳐 쓰고
 * (소수점 아래 3자리, 남은 양까지, domain-rules 2) 확인한다. 재료 추가는 커스텀 레시피 재료 바구니에 담는다(lib/custom-recipe-basket).
 */
export function UseIngredientSheet({
  ingredient,
  onClose,
  onConfirm,
  onAddToCustom,
  initialKind = "USED",
}: UseIngredientSheetProps) {
  // 시트는 주소가 없는 화면이라 열린 동안 화면 코드를 바꾼다(screen_viewed, X-Screen)
  useScreen("ingredient_consume", ingredient !== null);

  return (
    <BottomSheet isOpen={ingredient !== null} onClose={onClose} title={ingredient?.name ?? ""}>
      {/* 열 때마다 처음 값으로 되돌리려고 재료가 있을 때만 그린다 */}
      {ingredient && (
        <UseIngredientForm
          key={ingredient.id}
          ingredient={ingredient}
          initialKind={initialKind}
          onConfirm={onConfirm}
          onAddToCustom={onAddToCustom}
        />
      )}
    </BottomSheet>
  );
}

function UseIngredientForm({
  ingredient,
  initialKind,
  onConfirm,
  onAddToCustom,
}: {
  ingredient: FridgeIngredient;
  initialKind: SheetKind;
  onConfirm: UseIngredientSheetProps["onConfirm"];
  onAddToCustom: UseIngredientSheetProps["onAddToCustom"];
}) {
  const [kind, setKind] = useState<SheetKind>(initialKind);
  const unitLabel = FRIDGE_UNITS[ingredient.unit].label;
  // 남은 양까지만 뺄 수 있다(서버도 INSUFFICIENT_QUANTITY로 거절). 시트가 열린 동안 상한은 바뀌지 않는다.
  // 오류 문구의 상한은 입력칸 단위로 쓴다(1500g이 "1.5kg까지"로 보이지 않게, IngredientAmountSheet와 같음)
  const [schema] = useState(() =>
    amountSchemaWithMax(ingredient.amount, `${toAmountInput(ingredient.amount)}${unitLabel}`),
  );
  // 뺄 양은 남은 양 전부로 채워 연다. 남은 양보다 많이 쓰면 확인 버튼이 꺼진다
  const { register, handleSubmit, control } = useForm<AmountForm>({
    resolver: zodResolver(schema),
    defaultValues: { value: toAmountInput(ingredient.amount) },
  });
  const value = useWatch({ control, name: "value" }) ?? "";
  const error = schema.safeParse({ value }).error?.issues[0]?.message;
  const shownError = value.trim() ? error : undefined;
  const isAdd = kind === "ADD";

  const confirmAmount = handleSubmit(({ value: submitted }) => {
    if (kind !== "ADD") onConfirm(kind, Number(submitted));
  });

  return (
    <form
      className={styles.body}
      onSubmit={(event) => {
        // 재료 추가는 수량을 받지 않으므로 입력 검사 없이 담는다
        if (isAdd) {
          event.preventDefault();
          onAddToCustom();
          return;
        }
        void confirmAmount(event);
      }}
      noValidate
    >
      <p className={styles.remaining}>
        <span>남은 수량 {formatAmount(ingredient.amount, ingredient.unit)}</span>
        <ExpiryLabel status={ingredient.expiryStatus} text={ingredient.dDay} variant="badge" />
      </p>
      <SegmentedControl
        label="재료 사용 여부"
        options={SHEET_OPTIONS}
        value={kind}
        onChange={setKind}
      />
      {/* 열면 입력칸에 바로 포커스하고 채운 남은 양을 전체 선택(요리 뺄 양 시트와 같음).
          재료 추가로 열면 입력칸이 없어 시트에 포커스 */}
      {!isAdd && (
        <TextField
          {...register("value")}
          data-autofocus="select"
          aria-label={`${AMOUNT_LABELS[kind]}, ${unitLabel}`}
          placeholder={AMOUNT_PLACEHOLDER}
          inputMode="decimal"
          autoComplete="off"
          clearable={false}
          unit={unitLabel}
          errorMessage={shownError}
        />
      )}
      <p className={styles.notice}>버렸어요를 고르시면 이번 달 버린 식재료 금액에 더해져요</p>
      <Button type="submit" className={styles.confirm} disabled={!isAdd && Boolean(error)}>
        {isAdd ? "커스텀 재료에 담기" : "확인"}
      </Button>
    </form>
  );
}
