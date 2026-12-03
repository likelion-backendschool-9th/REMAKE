"use client";

import { useState } from "react";

import { BottomSheet } from "@/components/BottomSheet/BottomSheet";
import { Button } from "@/components/Button/Button";
import { Stepper } from "@/components/Stepper/Stepper";
import { formatAmount, FRIDGE_UNITS } from "@/lib/ingredients";

import {
  COOK_UNIT_RULES,
  type CookItem,
  parseCookAmountInput,
  roundCookAmount,
} from "../../_lib/cook";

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
 * 피그마 p4.1.1.2-레시피 사용 후 재료 차감-사용 재료 수량 수정(바텀시트/재료 사용, 5992-7325).
 * 보유량·레시피 권장량·남는 수량 안내, 세밀 스테퍼 + 직접 숫자 입력, 확인.
 * 뺄 양은 차감 최소값(단위별 min)부터 냉장고에 남은 양(remainingAmount)까지(API 32는 0 이하를 받지 않음).
 */
export function CookAmountSheet({ item, amount, onClose, onConfirm }: CookAmountSheetProps) {
  return (
    <BottomSheet isOpen={item !== null} onClose={onClose} title={item?.name ?? ""}>
      {/* 열 때마다 지금 값으로 되돌리려고 재료가 있을 때만 그린다 */}
      {item && (
        <CookAmountForm key={item.ingredientId} item={item} amount={amount} onConfirm={onConfirm} />
      )}
    </BottomSheet>
  );
}

function CookAmountForm({
  item,
  amount: initialAmount,
  onConfirm,
}: {
  item: CookItem;
  amount: number | null;
  onConfirm: (amount: number) => void;
}) {
  const { label } = FRIDGE_UNITS[item.unit];
  const { step, min: unitMin } = COOK_UNIT_RULES[item.unit];
  const min = Math.min(unitMin, item.remainingAmount);
  const max = item.remainingAmount;

  const [amount, setAmount] = useState(() =>
    roundCookAmount(Math.min(Math.max(initialAmount ?? min, min), max)),
  );
  const [inputText, setInputText] = useState(() => String(amount));

  const parsedInput = parseCookAmountInput(inputText, min, max);
  const effectiveAmount = parsedInput ?? amount;
  const isInputInvalid = parsedInput === null;
  const left = roundCookAmount(Math.max(0, max - effectiveAmount));

  const handleStepperChange = (next: number) => {
    const rounded = roundCookAmount(Math.min(Math.max(next, min), max));
    setAmount(rounded);
    setInputText(String(rounded));
  };

  const handleInputChange = (value: string) => {
    setInputText(value);
    const parsed = parseCookAmountInput(value, min, max);
    if (parsed !== null) {
      setAmount(parsed);
    }
  };

  const handleInputBlur = () => {
    if (parsedInput !== null) {
      setInputText(String(parsedInput));
    }
  };

  return (
    <div className={styles.body}>
      <div className={styles.summary}>
        <p className={styles.remaining}>남는 수량 {formatAmount(left, item.unit)}</p>
        <p className={styles.meta}>
          {item.amount !== null
            ? `보유 ${formatAmount(item.remainingAmount, item.unit)} · 레시피 권장 ${formatAmount(item.amount, item.unit)}`
            : `보유 ${formatAmount(item.remainingAmount, item.unit)} · 단위가 달라 직접 입력해 주세요`}
        </p>
      </div>

      <div className={styles.amount}>
        <span className={styles.amountLabel}>뺄 수량</span>
        <Stepper
          label="뺄 수량"
          value={effectiveAmount}
          onChange={handleStepperChange}
          step={step}
          min={min}
          max={max}
          formatValue={(value) => formatAmount(value, item.unit)}
        />
      </div>

      <div className={styles.directRow}>
        <label htmlFor="cook-amount-direct-input" className={styles.amountLabel}>
          직접 입력
        </label>
        <div className={styles.directField} data-invalid={isInputInvalid || undefined}>
          <input
            id="cook-amount-direct-input"
            type="text"
            inputMode="decimal"
            className={styles.directInput}
            value={inputText}
            onChange={(e) => handleInputChange(e.target.value)}
            onBlur={handleInputBlur}
            aria-invalid={isInputInvalid}
            aria-describedby={isInputInvalid ? "cook-amount-error" : undefined}
          />
          <span className={styles.directUnit}>{label}</span>
        </div>
      </div>
      {isInputInvalid && (
        <p id="cook-amount-error" className={styles.error} role="alert">
          {formatAmount(min, item.unit)} ~ {formatAmount(max, item.unit)} 사이 숫자로 입력해 주세요
          (소수 셋째 자리까지)
        </p>
      )}

      <Button
        className={styles.confirm}
        disabled={isInputInvalid}
        onClick={() => {
          if (parsedInput !== null) onConfirm(parsedInput);
        }}
      >
        확인
      </Button>
    </div>
  );
}
