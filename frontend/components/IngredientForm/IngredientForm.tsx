"use client";

import { useEffect, useRef, useState } from "react";

import { AltArrowRightIcon } from "@solar-icons/react/linear";

import { ExpiryDateSheet } from "@/components/ExpiryDateSheet/ExpiryDateSheet";
import { InfoBox } from "@/components/InfoBox/InfoBox";
import { IngredientAmountSheet } from "@/components/IngredientAmountSheet/IngredientAmountSheet";
import {
  IngredientTextSheet,
  type TextSheetCopyByKind,
} from "@/components/IngredientTextSheet/IngredientTextSheet";
import { SelectSheet } from "@/components/SelectSheet/SelectSheet";
import { SettingRow } from "@/components/SettingRow/SettingRow";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { Stepper } from "@/components/Stepper/Stepper";
import {
  AMOUNT_MAX,
  firstAmount,
  formatExpiry,
  formatPrice,
  type IngredientDraft,
  pickSampleUnit,
} from "@/lib/ingredient-form";
import {
  CATEGORIES,
  type CategoryCode,
  formatAmount,
  FRIDGE_UNITS,
  type FridgeUnit,
  getCategory,
  getStorage,
  STORAGES,
} from "@/lib/ingredients";

import { amountAfterUnitLookup } from "./unit-amount";

import styles from "./IngredientForm.module.css";

export type IngredientSheet = "name" | "category" | "storage" | "expiry" | "price" | "amount";

const CATEGORY_OPTIONS = CATEGORIES.map(({ code, name }) => ({ value: code, label: name }));
const STORAGE_OPTIONS = STORAGES.map(({ code, label }) => ({ value: code, label }));

type IngredientFormProps = {
  draft: IngredientDraft;
  onChange: (draft: IngredientDraft) => void;
  /** 재료명·가격 입력 시트 문구를 화면별로 바꾼다. 없으면 냉장고(p2.1·p2.2) 문구 */
  textSheetCopy?: TextSheetCopyByKind;
  /** 처음부터 열어 둘 시트. 미리보기용 */
  initialSheet?: IngredientSheet | null;
  /**
   * 재료명·카테고리를 바꿀 때 서버가 정한 단위를 받는 함수(API 14). 숫자는 그대로 두고 단위만 바뀐다.
   * 없으면 마크업 확인용 예시 단위를 쓴다(미리보기)
   */
  resolveUnit?: (name: string, categoryCode: CategoryCode | null) => Promise<FridgeUnit>;
  /** 단위를 다시 받지 않고 지금 단위를 그대로 둔다. 장바구니·옛 영수증 예외 단위처럼 사전과 다른 단위(unitFollowsName=false)일 때 */
  keepUnit?: boolean;
  /** 등록 전 OCR 결과: 단위가 바뀌면 이전 숫자를 재사용하지 않고 전체 수량을 다시 확인한다. */
  resetAmountOnUnitChange?: boolean;
  /** 단위를 받지 못했을 때(네트워크 오류 등). 화면이 토스트로 알린다 */
  onUnitError?: (error: unknown) => void;
  /**
   * 수량 입력. stepper=냉장고(p2.1·p2.2, 서버가 고른 단위로 칸을 움직임).
   * sheet=영수증(p3.3.1·p3.3.2, 행을 누르면 수량 시트가 열린다. 단위는 서버 값을 유지).
   */
  amountInput?: "stepper" | "sheet";
  /** 수량이 없을 때 빨간 "측정 불가". OCR이 양을 못 읽은 수정 화면(p3.3.1) */
  unmeasuredAmount?: boolean;
  /**
   * 수량의 최댓값. 사용·폐기 기록이 있는 재료 수정(p2.1)은 지금 남은 양을 넘을 수 없어(#609) 이 값을 넘기고,
   * 수량 행 이름을 "남은 양"으로 바꾼다. 없으면 AMOUNT_MAX
   */
  amountMax?: number;
};

/**
 * 재료 입력 카드와 안내 박스. 냉장고 재료 추가(p2.2)·수정(p2.1), 영수증 재료 추가(p3.3.2)·수정(p3.3.1)이 같이 쓴다.
 * 행을 누르면 값 시트가 열린다: 재료명·가격=글 입력, 카테고리·보관 위치=선택, 소비 기한=휠.
 * 냉장고 수량은 스테퍼이고, 재료명을 쓰기 전에는 꺼져 있다(단위를 서버가 재료명으로 고름, domain-rules 2).
 * 영수증 수량은 행을 누르면 수량만 고르는 시트가 열린다. 단위는 서버가 정한 값을 유지한다(domain-rules 2, #588).
 */
export function IngredientForm({
  draft,
  onChange: onChangeDraft,
  textSheetCopy,
  initialSheet = null,
  resolveUnit,
  keepUnit = false,
  resetAmountOnUnitChange = false,
  onUnitError,
  amountInput = "stepper",
  unmeasuredAmount = false,
  amountMax,
}: IngredientFormProps) {
  const [sheet, setSheet] = useState<IngredientSheet | null>(initialSheet);
  const closeSheet = () => setSheet(null);
  // 단위 응답이 늦게 와도 그때의 최신 입력 값에 합치고, 더 새로 보낸 요청이 있으면 옛 응답은 버린다
  const latestDraft = useRef(draft);
  const unitRequest = useRef(0);
  const resolvedUnit = useRef(draft.unit);
  useEffect(() => {
    latestDraft.current = draft;
  });
  // 바꾸는 즉시 최신 값을 적어 둔다(캐시된 단위 응답이 렌더 전에 와도 방금 바꾼 값에 합쳐짐)
  const onChange = (next: IngredientDraft) => {
    latestDraft.current = next;
    onChangeDraft(next);
  };

  const update = (patch: Partial<IngredientDraft>) => {
    onChange({ ...draft, ...patch });
    closeSheet();
  };

  // 서버에 단위를 다시 물어야 하는지(API 14). 이름이 없거나 단위를 그대로 두는 재료(keepUnit)는 묻지 않는다
  const needsUnitLookup = (name: string) => Boolean(resolveUnit) && !keepUnit && name.trim() !== "";

  // 단위를 서버에 다시 묻는다(API 14, 카테고리가 있으면 함께). 숫자는 그대로, 수량이 아직 없을 때만 한 칸으로.
  // 묻는 동안(그리고 실패했을 때)은 단위를 비워 두어 저장 버튼이 꺼진다: 이전 단위로 저장하면 화면과 서버 단위가 어긋난다
  const refreshUnit = (name: string, categoryCode: CategoryCode | null) => {
    if (!resolveUnit || !needsUnitLookup(name)) return;
    const requestId = ++unitRequest.current;
    resolveUnit(name.trim(), categoryCode).then(
      (unit) => {
        if (requestId !== unitRequest.current) return;
        const current = latestDraft.current;
        const changedUnit = resolvedUnit.current !== null && resolvedUnit.current !== unit;
        resolvedUnit.current = unit;
        onChange({
          ...current,
          unit,
          amount: amountAfterUnitLookup(current.amount, unit, changedUnit, resetAmountOnUnitChange),
        });
      },
      (error: unknown) => {
        if (requestId === unitRequest.current) onUnitError?.(error);
      },
    );
  };

  const handleName = (name: string) => {
    if (resolveUnit || keepUnit) {
      update({ name, ...(needsUnitLookup(name) && { unit: null }) });
      refreshUnit(name, draft.categoryCode);
      return;
    }
    // 미리보기: 서버 없이 예시 단위
    const unit = pickSampleUnit(name);
    update({ name, unit, amount: draft.unit ? draft.amount : firstAmount(unit) });
  };

  const unit = draft.unit;

  return (
    <>
      <div className={styles.card}>
        <SettingRow
          label="재료명"
          value={draft.name}
          placeholder="작성하지 않음"
          onClick={() => setSheet("name")}
          className={styles.row}
        />
        <SettingRow
          label="카테고리"
          value={draft.categoryCode ? getCategory(draft.categoryCode).name : undefined}
          onClick={() => setSheet("category")}
          className={styles.row}
        />
        <SettingRow
          label="보관 위치"
          value={draft.storage ? getStorage(draft.storage).label : undefined}
          onClick={() => setSheet("storage")}
          className={styles.row}
        />
        <SettingRow
          label="소비 기한"
          value={draft.expirationDate ? formatExpiry(draft.expirationDate) : undefined}
          onClick={() => setSheet("expiry")}
          className={styles.row}
        />
        <SettingRow
          label="재료 가격"
          value={draft.price === null ? undefined : formatPrice(draft.price)}
          placeholder="작성하지 않음"
          onClick={() => setSheet("price")}
          className={styles.row}
        />
        {amountInput === "sheet" ? (
          <SettingRow
            label="재료 수량"
            value={
              unit && draft.amount > 0
                ? formatAmount(draft.amount, unit)
                : unmeasuredAmount
                  ? "측정 불가"
                  : undefined
            }
            valueTone={(!unit || draft.amount <= 0) && unmeasuredAmount ? "danger" : undefined}
            disabled={!unit}
            onClick={() => setSheet("amount")}
            className={styles.row}
          />
        ) : (
          <SettingRow
            label={amountMax === undefined ? "재료 수량" : "남은 양"}
            className={styles.amountRow}
            control={() => (
              <Stepper
                label={amountMax === undefined ? "재료 수량" : "남은 양"}
                value={draft.amount}
                step={unit ? FRIDGE_UNITS[unit].step : 1}
                min={unit ? Math.min(FRIDGE_UNITS[unit].step, amountMax ?? AMOUNT_MAX) : 0}
                max={Math.min(AMOUNT_MAX, amountMax ?? AMOUNT_MAX)}
                disabled={!unit}
                formatValue={(value) => (unit ? formatAmount(value, unit) : "-")}
                onChange={(amount) => onChange({ ...draft, amount })}
              />
            )}
          />
        )}
      </div>

      <IngredientInfo />

      {(sheet === "name" || sheet === "price") && (
        <IngredientTextSheet
          kind={sheet}
          copy={textSheetCopy?.[sheet]}
          defaultValue={
            sheet === "name" ? draft.name : draft.price === null ? "" : String(draft.price)
          }
          onClose={closeSheet}
          onConfirm={(value) =>
            sheet === "name"
              ? handleName(value)
              : update({ price: value === "" ? null : Number(value) })
          }
        />
      )}
      {sheet === "expiry" && (
        <ExpiryDateSheet
          defaultValue={draft.expirationDate}
          onClose={closeSheet}
          onConfirm={(expirationDate) => update({ expirationDate })}
        />
      )}
      <SelectSheet
        isOpen={sheet === "category"}
        onClose={closeSheet}
        title="카테고리"
        options={CATEGORY_OPTIONS}
        defaultValues={draft.categoryCode ? [draft.categoryCode] : []}
        onConfirm={([categoryCode]) => {
          update({ categoryCode, ...(needsUnitLookup(draft.name) && { unit: null }) });
          refreshUnit(draft.name, categoryCode);
        }}
      />
      <SelectSheet
        isOpen={sheet === "storage"}
        onClose={closeSheet}
        title="보관 위치"
        options={STORAGE_OPTIONS}
        defaultValues={draft.storage ? [draft.storage] : []}
        onConfirm={([storage]) => update({ storage })}
      />
      {sheet === "amount" && unit && (
        <IngredientAmountSheet
          defaultAmount={draft.amount}
          unit={unit}
          onClose={closeSheet}
          onConfirm={(amount) => update({ amount })}
        />
      )}
    </>
  );
}

function IngredientInfo() {
  return (
    <InfoBox className={styles.info}>
      정보가 구체적일수록 AI가 남은 용량에 딱 맞는 계량법과 재료 상태에 가장 어울리는 맞춤형
      조리법을 만들어 드립니다
    </InfoBox>
  );
}

const SKELETON_LABELS = [
  "재료명",
  "카테고리",
  "보관 위치",
  "소비 기한",
  "재료 가격",
  "재료 수량",
] as const;

/**
 * 불러오는 중 입력 카드(피그마 p3.3.1·p3.3.2 스켈레톤): 이름은 그대로, 값 자리만 회색.
 * 수량도 다른 행과 같은 회색 칸과 화살표다. 누를 수 있는 것이 없도록 행을 버튼으로 만들지 않는다.
 */
export function IngredientFormSkeleton() {
  return (
    <>
      <div className={styles.card} aria-busy="true">
        {SKELETON_LABELS.map((label) => (
          <SettingRow
            key={label}
            label={label}
            className={styles.row}
            control={() => (
              <span className={styles.skeletonValue} aria-hidden="true">
                <Skeleton width="4.5rem" height="1rem" />
                <AltArrowRightIcon className={styles.skeletonArrow} />
              </span>
            )}
          />
        ))}
      </div>
      <IngredientInfo />
    </>
  );
}
