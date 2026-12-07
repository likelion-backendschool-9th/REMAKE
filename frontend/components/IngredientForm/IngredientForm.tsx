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
import {
  firstAmount,
  formatExpiry,
  formatPrice,
  type IngredientDraft,
  pickSampleUnit,
  type ResolvedUnit,
} from "@/lib/ingredient-form";
import {
  CATEGORIES,
  type CategoryCode,
  formatAmount,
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
   * 재료명·카테고리를 바꿀 때 서버가 정한 단위와 출처를 받는 함수(API 14). 숫자는 그대로 두고 단위만 바뀐다.
   * 없으면 마크업 확인용 예시 단위를 쓴다(미리보기)
   */
  resolveUnit?: (name: string, categoryCode: CategoryCode | null) => Promise<ResolvedUnit>;
  /**
   * 사전에 없어 기본값 개로 정한 재료(unitSource=DEFAULT)면 수량 시트에서 단위 칩을 고르게 한다(#642).
   * 처음 넣는 화면만 켠다: 냉장고 재료 추가(p2.2), 영수증 재료 수정·추가(p3.3.1·p3.3.2, 등록 전이라 처음 넣는 것과 같음).
   * 냉장고 재료 수정(p2.1)은 끈다. 이미 쌓인 기록·장바구니 연결이 있어 서버도 수정에서는 단위를 바꾸지 않는다
   */
  unitChoice?: boolean;
  /** 입력 카드 아래 안내 문구. add=재료 추가(p2.2·p3.3.2), edit=재료 수정(p2.1·p3.3.1) */
  info?: InfoKind;
  /** 단위를 다시 받지 않고 지금 단위를 그대로 둔다. 장바구니·옛 영수증 예외 단위처럼 사전과 다른 단위(unitFollowsName=false)일 때 */
  keepUnit?: boolean;
  /** 등록 전 OCR 결과: 단위가 바뀌면 이전 숫자를 재사용하지 않고 전체 수량을 다시 확인한다. */
  resetAmountOnUnitChange?: boolean;
  /**
   * 단위를 받았을 때 빈 수량을 단위 한 칸으로 채운다(영수증 재료 추가). 냉장고 재료 추가·수정은 false:
   * 빈 칸으로 두어 사용자가 수량 시트에서 직접 쓰고, 그 전에는 저장 버튼이 꺼져 있다
   */
  fillAmountOnUnit?: boolean;
  /** 단위를 받지 못했을 때(네트워크 오류 등). 화면이 토스트로 알린다 */
  onUnitError?: (error: unknown) => void;
  /**
   * 재료명 시트에서 확인을 누르면 서버 단위(API 14)를 받을 때까지 버튼을 로딩으로 두고, 받은 뒤 이름·단위를 함께 넣고 닫는다.
   * 실패하면 시트를 연 채 onUnitError로 알린다. 냉장고 재료 추가·수정(p2.1·p2.2)에서 켠다.
   * 끄면(영수증) 이름을 바로 넣고 시트를 닫은 뒤 단위를 받는다
   */
  waitForUnitOnName?: boolean;
  /** 수량이 없을 때 빨간 "측정 불가". OCR이 양을 못 읽은 수정 화면(p3.3.1) */
  unmeasuredAmount?: boolean;
  /** 영수증 수량 시트(p3.3.1·p3.3.2): g·kg·ml·L일 때 구매한 총 무게·용량 안내를 보인다 */
  receiptAmountSheet?: boolean;
};

/**
 * 재료 입력 카드와 안내 박스. 냉장고 재료 추가(p2.2)·수정(p2.1), 영수증 재료 추가(p3.3.2)·수정(p3.3.1)이 같이 쓴다.
 * 행을 누르면 값 시트가 열린다: 재료명·가격=글 입력, 카테고리·보관 위치=선택, 소비 기한=휠, 수량=숫자 입력.
 * 수량은 단위가 정해지기 전(재료명을 쓰기 전·단위를 받는 중)에는 꺼져 있다(단위를 서버가 재료명으로 고름, domain-rules 2).
 * 수량 시트는 서버가 정한 단위로 수량을 받는다(#588). 사전에 없는 재료는 화면이 허용하면 단위 칩으로 고른다(unitChoice, #642).
 */
export function IngredientForm({
  draft,
  onChange: onChangeDraft,
  textSheetCopy,
  initialSheet = null,
  resolveUnit,
  keepUnit = false,
  resetAmountOnUnitChange = false,
  fillAmountOnUnit = true,
  onUnitError,
  waitForUnitOnName = false,
  unmeasuredAmount = false,
  receiptAmountSheet = false,
  unitChoice = false,
  info = "add",
}: IngredientFormProps) {
  const [sheet, setSheet] = useState<IngredientSheet | null>(initialSheet);
  const closeSheet = () => setSheet(null);
  // 재료명 시트에서 확인한 뒤 단위(API 14)를 기다리는 중(waitForUnitOnName)
  const [isNamePending, setIsNamePending] = useState(false);
  // 단위 응답이 늦게 와도 그때의 최신 입력 값에 합치고, 더 새로 보낸 요청이 있으면 옛 응답은 버린다
  const latestDraft = useRef(draft);
  const unitRequest = useRef(0);
  const resolvedUnit = useRef(draft.unit);
  // 수량 시트 칩으로 고른 단위(서버 단위와 다를 때만). 재료명·카테고리 변경으로 서버 단위로 돌아가면 그 숫자를 버린다.
  // 다시 연 영수증 품목처럼 처음부터 고른 단위(기본값 개가 아닌 DEFAULT)로 시작할 수 있다
  const pickedUnit = useRef<FridgeUnit | null>(
    draft.unitSource === "DEFAULT" && draft.unit !== null && draft.unit !== "EA"
      ? draft.unit
      : null,
  );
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

  const unitAmountMode = resetAmountOnUnitChange ? "reset" : fillAmountOnUnit ? "fill" : "keep";

  // 받은 단위·출처를 최신 입력 값에 합친다. 숫자는 그대로 두고, 빈 수량은 unitAmountMode대로(unit-amount.ts).
  // 칩으로 고른 단위가 서버 단위로 돌아가면 고른 단위로 쓴 숫자는 버린다
  const applyUnit = ({ unit, unitSource }: ResolvedUnit, patch?: Partial<IngredientDraft>) => {
    const current = latestDraft.current;
    const changedUnit = resolvedUnit.current !== null && resolvedUnit.current !== unit;
    const replacesPickedUnit = pickedUnit.current !== null && pickedUnit.current !== unit;
    resolvedUnit.current = unit;
    pickedUnit.current = null;
    onChange({
      ...current,
      ...patch,
      unit,
      unitSource,
      amount: amountAfterUnitLookup(
        current.amount,
        unit,
        changedUnit,
        unitAmountMode,
        replacesPickedUnit,
      ),
    });
  };

  // 단위를 서버에 다시 묻는다(API 14, 카테고리가 있으면 함께).
  // 묻는 동안(그리고 실패했을 때)은 단위를 비워 두어 저장 버튼이 꺼진다: 이전 단위로 저장하면 화면과 서버 단위가 어긋난다
  const refreshUnit = (name: string, categoryCode: CategoryCode | null) => {
    if (!resolveUnit || !needsUnitLookup(name)) return;
    const requestId = ++unitRequest.current;
    resolveUnit(name.trim(), categoryCode).then(
      (resolved) => {
        if (requestId === unitRequest.current) applyUnit(resolved);
      },
      (error: unknown) => {
        if (requestId === unitRequest.current) onUnitError?.(error);
      },
    );
  };

  // 재료명을 확인하면 단위를 받을 때까지 시트를 열어 두고 버튼을 로딩으로 둔다(waitForUnitOnName)
  const confirmNameAfterUnit = (name: string) => {
    if (!resolveUnit) return;
    // 이름이 그대로이고 단위도 있으면 다시 묻지 않는다
    if (name === draft.name.trim() && draft.unit) {
      update({ name });
      return;
    }
    const requestId = ++unitRequest.current;
    setIsNamePending(true);
    resolveUnit(name, draft.categoryCode).then(
      (resolved) => {
        if (requestId !== unitRequest.current) return;
        setIsNamePending(false);
        applyUnit(resolved, { name });
        closeSheet();
      },
      (error: unknown) => {
        if (requestId !== unitRequest.current) return;
        setIsNamePending(false);
        onUnitError?.(error);
      },
    );
  };

  // 단위를 기다리는 중에 시트를 닫으면 그 이름은 넣지 않는다. 앞서 묻던 단위(카테고리 변경)가 있었으면 다시 묻는다
  const closeNameSheet = () => {
    if (isNamePending) {
      unitRequest.current += 1;
      setIsNamePending(false);
      const current = latestDraft.current;
      if (current.unit === null) refreshUnit(current.name, current.categoryCode);
    }
    closeSheet();
  };

  const handleName = (name: string) => {
    if (waitForUnitOnName && !keepUnit && needsUnitLookup(name)) {
      confirmNameAfterUnit(name.trim());
      return;
    }
    if (resolveUnit || keepUnit) {
      update({ name, ...(needsUnitLookup(name) && { unit: null }) });
      refreshUnit(name, draft.categoryCode);
      return;
    }
    // 미리보기: 서버 없이 예시 단위(사전 예시에 없는 이름은 기본값 개, DEFAULT). 칩으로 고른 단위가 돌아가는 규칙은 실제와 같다
    const { unit, unitSource } = pickSampleUnit(name);
    const replacesPickedUnit = pickedUnit.current !== null && pickedUnit.current !== unit;
    pickedUnit.current = null;
    resolvedUnit.current = unit;
    update({
      name,
      unit,
      unitSource,
      amount: replacesPickedUnit
        ? amountAfterUnitLookup(draft.amount, unit, true, unitAmountMode, true)
        : draft.unit || !fillAmountOnUnit
          ? draft.amount
          : firstAmount(unit),
    });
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
      </div>

      <IngredientInfo kind={info} />

      {(sheet === "name" || sheet === "price") && (
        <IngredientTextSheet
          kind={sheet}
          copy={textSheetCopy?.[sheet]}
          defaultValue={
            sheet === "name" ? draft.name : draft.price === null ? "" : String(draft.price)
          }
          isPending={sheet === "name" && isNamePending}
          onClose={sheet === "name" ? closeNameSheet : closeSheet}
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
          unitChoice={unitChoice && draft.unitSource === "DEFAULT"}
          variant={receiptAmountSheet ? "receipt" : "fridge"}
          onClose={closeSheet}
          onConfirm={(amount, nextUnit) => {
            pickedUnit.current = nextUnit !== resolvedUnit.current ? nextUnit : null;
            update({ amount, unit: nextUnit });
          }}
        />
      )}
    </>
  );
}

/** 입력 카드 아래 안내(피그마 p2.2·p3.3.2 재료 추가 6510:11357, p2.1·p3.3.1 재료 수정 6514:11419) */
const INFO_TEXT = {
  add: "정보를 구체적으로 입력할수록 AI가 맞춤 계량법과 조리법을 만들어 드려요. 레시피와 단위가 다르면 요리 후 차감량을 직접 입력해야 해요",
  edit: "무게와 소비기한은 추정값이니 확인해 주세요. 재료명과 단위가 장바구니와 다르면 자동 차감되지 않고, 냉장고 추가 후에는 단위를 수정할 수 없어요.",
} as const;

type InfoKind = keyof typeof INFO_TEXT;

function IngredientInfo({ kind }: { kind: InfoKind }) {
  return (
    <InfoBox variant="section" className={styles.info}>
      {INFO_TEXT[kind]}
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
export function IngredientFormSkeleton({ info = "add" }: { info?: InfoKind }) {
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
      <IngredientInfo kind={info} />
    </>
  );
}
