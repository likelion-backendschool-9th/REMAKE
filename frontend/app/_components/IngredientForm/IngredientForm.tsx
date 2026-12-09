"use client";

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
import { formatExpiry, formatPrice } from "@/lib/ingredient-form";
import { CATEGORIES, formatAmount, getCategory, getStorage, STORAGES } from "@/lib/ingredients";

import { type IngredientFormOptions, useIngredientForm } from "./hook";

import styles from "./ingredientForm.module.css";

export type IngredientSheet = "name" | "category" | "storage" | "expiry" | "price" | "amount";

const CATEGORY_OPTIONS = CATEGORIES.map(({ code, name }) => ({ value: code, label: name }));
const STORAGE_OPTIONS = STORAGES.map(({ code, label }) => ({ value: code, label }));

type IngredientFormProps = IngredientFormOptions & {
  /** 재료명·가격 입력 시트 문구를 화면별로 바꾼다. 없으면 냉장고(p2.1·p2.2) 문구 */
  textSheetCopy?: TextSheetCopyByKind;
  /**
   * 사전에 없어 기본값 개로 정한 재료(unitSource=DEFAULT)면 수량 시트에서 단위 칩을 고르게 한다(#642).
   * 처음 넣는 화면만 켠다: 냉장고 재료 추가(p2.2), 영수증 재료 수정·추가(p3.3.1·p3.3.2, 등록 전이라 처음 넣는 것과 같음).
   * 냉장고 재료 수정(p2.1)은 끈다. 이미 쌓인 기록·장바구니 연결이 있어 서버도 수정에서는 단위를 바꾸지 않는다
   */
  unitChoice?: boolean;
  /** 입력 카드 아래 안내 문구. add=재료 추가(p2.2·p3.3.2), edit=재료 수정(p2.1·p3.3.1) */
  info?: InfoKind;
  /** 수량이 없을 때 빨간 "측정 불가". OCR이 양을 못 읽은 수정 화면(p3.3.1) */
  unmeasuredAmount?: boolean;
  /** 영수증 수량 시트(p3.3.1·p3.3.2): g·kg·ml·L일 때 구매한 총 무게·용량 안내를 보인다 */
  receiptAmountSheet?: boolean;
  /**
   * 수량의 최댓값. 사용·폐기 기록이 있는 재료 수정(p2.1)은 지금 남은 양을 넘을 수 없어(#609) 이 값을 넘기고,
   * 수량 행 이름을 "남은 양"으로 바꾼다. 수량 시트가 이 값보다 큰 수량을 막는다. 없으면 AMOUNT_MAX
   */
  amountMax?: number;
  /** 재료 가격 행을 숨긴다. 냉장고에서 같은 재료·같은 소비기한으로 묶인 재료(#614)는 가격이 넣은 것마다 달라 한꺼번에 고치지 않는다 */
  hidePrice?: boolean;
};

/**
 * 재료 입력 카드와 안내 박스. 냉장고 재료 추가(p2.2)·수정(p2.1), 영수증 재료 추가(p3.3.2)·수정(p3.3.1)이 같이 쓴다.
 * 행을 누르면 값 시트가 열린다: 재료명·가격=글 입력, 카테고리·보관 위치=선택, 소비 기한=휠, 수량=숫자 입력.
 * 수량은 단위가 정해지기 전(재료명을 쓰기 전·단위를 받는 중)에는 꺼져 있다(단위를 서버가 재료명으로 고름, domain-rules 2).
 * 수량 시트는 서버가 정한 단위로 수량을 받는다(#588). 사전에 없는 재료는 화면이 허용하면 단위 칩으로 고른다(unitChoice, #642).
 */
export function IngredientForm({
  textSheetCopy,
  unmeasuredAmount = false,
  receiptAmountSheet = false,
  unitChoice = false,
  info = "add",
  amountMax,
  hidePrice = false,
  ...options
}: IngredientFormProps) {
  const { draft } = options;
  const {
    sheet,
    openSheet,
    closeSheet,
    closeNameSheet,
    isNamePending,
    update,
    handleName,
    handleCategory,
  } = useIngredientForm(options);
  const unit = draft.unit;

  return (
    <>
      <div className={styles.card}>
        <SettingRow
          label="재료명"
          value={draft.name}
          placeholder="작성하지 않음"
          onClick={() => openSheet("name")}
          className={styles.row}
        />
        <SettingRow
          label="카테고리"
          value={draft.categoryCode ? getCategory(draft.categoryCode).name : undefined}
          onClick={() => openSheet("category")}
          className={styles.row}
        />
        <SettingRow
          label="보관 위치"
          value={draft.storage ? getStorage(draft.storage).label : undefined}
          onClick={() => openSheet("storage")}
          className={styles.row}
        />
        <SettingRow
          label="소비기한"
          value={draft.expirationDate ? formatExpiry(draft.expirationDate) : undefined}
          onClick={() => openSheet("expiry")}
          className={styles.row}
        />
        {!hidePrice && (
          <SettingRow
            label="재료 가격"
            value={draft.price === null ? undefined : formatPrice(draft.price)}
            placeholder="작성하지 않음"
            onClick={() => openSheet("price")}
            className={styles.row}
          />
        )}
        <SettingRow
          label={amountMax === undefined ? "재료 수량" : "남은 양"}
          value={
            unit && draft.amount > 0
              ? formatAmount(draft.amount, unit)
              : unmeasuredAmount
                ? "측정 불가"
                : undefined
          }
          valueTone={(!unit || draft.amount <= 0) && unmeasuredAmount ? "danger" : undefined}
          disabled={!unit}
          onClick={() => openSheet("amount")}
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
        onConfirm={([categoryCode]) => handleCategory(categoryCode)}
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
          max={amountMax}
          onClose={closeSheet}
          onConfirm={(amount, nextUnit) => update({ amount, unit: nextUnit })}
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
  "소비기한",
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
