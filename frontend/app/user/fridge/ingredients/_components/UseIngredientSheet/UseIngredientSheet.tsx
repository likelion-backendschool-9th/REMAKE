"use client";

import { useState } from "react";

import { BottomSheet } from "@/components/BottomSheet/BottomSheet";
import { Button } from "@/components/Button/Button";
import { ExpiryLabel } from "@/components/ExpiryLabel/ExpiryLabel";
import { SegmentedControl } from "@/components/SegmentedControl/SegmentedControl";
import { Stepper } from "@/components/Stepper/Stepper";
import { TextButton } from "@/components/TextButton/TextButton";
import { useScreen } from "@/hooks/useScreen";
import { formatAmount, getConsumeStep } from "@/lib/ingredients";

import type { FridgeIngredient } from "../../_lib/fridge";

import styles from "./UseIngredientSheet.module.css";

export type UseKind = "USED" | "DISCARDED";

/** 시트에서 고르는 일: 커스텀 레시피 재료에 담기(ADD) 또는 사용·폐기 */
export type SheetKind = "ADD" | UseKind;

const SHEET_OPTIONS = [
  { value: "ADD", label: "재료 담기" },
  { value: "USED", label: "사용했어요" },
  { value: "DISCARDED", label: "버렸어요" },
] as const satisfies readonly { value: SheetKind; label: string }[];

/** 고른 일마다 수량 줄 이름과 버튼 글자(피그마 6431:7961 담기 / 6431:8004 사용 / 6431:8050 폐기) */
const SHEET_TEXT: Record<SheetKind, { amountLabel: string | null; confirmLabel: string }> = {
  // 커스텀 레시피 생성(API 28)은 재료 id만 받아 담을 수량을 보낼 수 없다. 피그마의 "담을 수량" 줄은 두지 않는다(2026-12-05 결정)
  ADD: { amountLabel: null, confirmLabel: "커스텀 재료에 담기" },
  USED: { amountLabel: "사용 수량", confirmLabel: "사용하기" },
  DISCARDED: { amountLabel: "버린 수량", confirmLabel: "버리기" },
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
 * 피그마 바텀시트/재료 사용/커스텀 담기(UseIngredientSheet). 냉장고에서 재료 행을 누르면 뜬다.
 * 재료 담기 / 사용했어요 / 버렸어요. 사용·폐기는 수량을 고르고(남은 양을 넘지 않게 막음, domain-rules 2),
 * 재료 담기는 커스텀 레시피 재료 바구니에 담는다(lib/custom-recipe-basket).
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
  const step = getConsumeStep(ingredient.unit, ingredient.categoryCode);
  const [kind, setKind] = useState<SheetKind>(initialKind);
  // 한 번에 빼는 기본 양: 한 칸(step). 남은 양이 더 적으면 남은 양
  const [amount, setAmount] = useState(Math.min(step, ingredient.amount));
  const { amountLabel, confirmLabel } = SHEET_TEXT[kind];

  const confirm = () => {
    if (kind === "ADD") onAddToCustom();
    else onConfirm(kind, amount);
  };

  return (
    <div className={styles.body}>
      <div className={styles.remaining}>
        <p className={styles.remainingInfo}>
          <span>남은 수량 {formatAmount(ingredient.amount, ingredient.unit)}</span>
          <ExpiryLabel status={ingredient.expiryStatus} text={ingredient.dDay} variant="badge" />
        </p>
        {amountLabel && ingredient.amount > step && (
          <TextButton
            tone="primary"
            disabled={amount === ingredient.amount}
            aria-label="남은 수량 전부 선택"
            onClick={() => setAmount(ingredient.amount)}
          >
            전부
          </TextButton>
        )}
      </div>
      <SegmentedControl
        label="재료 사용 여부"
        options={SHEET_OPTIONS}
        value={kind}
        onChange={setKind}
      />
      {amountLabel && (
        <div className={styles.amount}>
          <span className={styles.amountLabel}>{amountLabel}</span>
          <Stepper
            label={amountLabel}
            value={amount}
            onChange={setAmount}
            step={step}
            min={Math.min(step, ingredient.amount)}
            max={ingredient.amount}
            formatValue={(value) => formatAmount(value, ingredient.unit)}
          />
        </div>
      )}
      <p className={styles.notice}>버렸어요를 고르시면 이번 달 버린 식재료 금액에 더해져요</p>
      <Button className={styles.confirm} onClick={confirm}>
        {confirmLabel}
      </Button>
    </div>
  );
}
