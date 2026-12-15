"use client";

import { useId } from "react";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { Checkbox } from "@/components/Checkbox/Checkbox";
import { Drawer } from "@/components/Drawer/Drawer";
import { EmptyState } from "@/components/EmptyState/EmptyState";
import { ExpiryLabel } from "@/components/ExpiryLabel/ExpiryLabel";
import { IngredientRow } from "@/components/IngredientRow/IngredientRow";
import { formatAmount, getIngredientImage, getStorage } from "@/lib/ingredients";

import { isPickableIngredient, type PickableIngredient } from "../../_lib/custom-recipe";
import { useIngredientPicker } from "./hook";

import styles from "./ingredientPickerDrawer.module.css";

type IngredientPickerDrawerProps = {
  isOpen: boolean;
  onClose: () => void;
  /** 내 냉장고 재료(API 12). 서버 순서 그대로(소비기한 급한 순) */
  ingredients: PickableIngredient[];
  /** 열 때 체크해 둘 재료 ID */
  defaultIds: readonly number[];
  onConfirm: (ids: number[]) => void;
};

/**
 * 피그마 p4.1.2-커스텀 레시피 생성-드로워 디세이블·액티브: 내 냉장고 재료를 여러 개 골라 레시피에 넣는다.
 * 맨 위 "전체 선택(N개)"로 한 번에 고르거나 풀 수 있다(피그마 11/27).
 * 하나도 안 고르면 "선택"이 꺼지고, 고르면 "N개의 재료 선택".
 */
export function IngredientPickerDrawer({
  isOpen,
  onClose,
  ingredients,
  defaultIds,
  onConfirm,
}: IngredientPickerDrawerProps) {
  return (
    <Drawer isOpen={isOpen} onClose={onClose} title="재료 선택" contentClassName={styles.content}>
      {/* 열 때마다 체크를 처음 값으로 되돌리려고 열려 있을 때만 그린다 */}
      {isOpen && (
        <PickerBody ingredients={ingredients} defaultIds={defaultIds} onConfirm={onConfirm} />
      )}
    </Drawer>
  );
}

function PickerBody({
  ingredients,
  defaultIds,
  onConfirm,
}: Pick<IngredientPickerDrawerProps, "ingredients" | "defaultIds" | "onConfirm">) {
  const selectAllId = useId();
  const { pickableCount, selectedIds, isAllSelected, isChecked, toggleAll, toggle } =
    useIngredientPicker({ ingredients, defaultIds });

  return (
    <>
      {ingredients.length === 0 ? (
        // 피그마에 없는 상태. 냉장고 빈 목록 문구(p2)를 따른다
        <EmptyState>냉장고에 재료가 없어요</EmptyState>
      ) : (
        <>
          <label htmlFor={selectAllId} className={styles.selectAll}>
            <Checkbox
              id={selectAllId}
              checked={isAllSelected}
              onChange={toggleAll}
              disabled={pickableCount === 0}
            />
            전체 선택({pickableCount}개)
          </label>
          <ul className={styles.list}>
            {ingredients.map((ingredient) => {
              const disabled = !isPickableIngredient(ingredient);
              const isNonCookingExcluded = disabled && ingredient.isExpired !== true;
              const baseDescription = `${getStorage(ingredient.storage).place} · ${formatAmount(ingredient.amount, ingredient.unit)}`;
              const description = isNonCookingExcluded
                ? `${baseDescription} · 레시피 제외`
                : baseDescription;
              return (
                <li key={ingredient.id}>
                  <label className={styles.row} data-disabled={disabled ? "true" : undefined}>
                    <Checkbox
                      checked={isChecked(ingredient.id)}
                      onChange={() => toggle(ingredient.id)}
                      disabled={disabled}
                      aria-label={ingredient.name}
                    />
                    <IngredientRow
                      name={ingredient.name}
                      imageSrc={getIngredientImage(ingredient.categoryCode, ingredient.imageUrl)}
                      imageFrame="square"
                      description={description}
                      trailing={
                        <ExpiryLabel status={ingredient.expiryStatus} text={ingredient.dDay} />
                      }
                      className={styles.ingredient}
                    />
                  </label>
                </li>
              );
            })}
          </ul>
        </>
      )}

      <BottomBar>
        <Button disabled={selectedIds.length === 0} onClick={() => onConfirm(selectedIds)}>
          {selectedIds.length === 0 ? "선택" : `${selectedIds.length}개의 재료 선택`}
        </Button>
      </BottomBar>
    </>
  );
}
