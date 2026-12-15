import { useState } from "react";

import { isPickableIngredient, type PickableIngredient } from "../../_lib/custom-recipe";

export type IngredientPickerOptions = {
  /** 내 냉장고 재료(API 12). 서버 순서 그대로(소비기한 급한 순) */
  ingredients: PickableIngredient[];
  /** 열 때 체크해 둘 재료 ID */
  defaultIds: readonly number[];
};

/** 드로워에서 고른 재료 집합과 전체 선택·하나씩 토글 */
export function useIngredientPicker({ ingredients, defaultIds }: IngredientPickerOptions) {
  const [selected, setSelected] = useState<ReadonlySet<number>>(() => new Set(defaultIds));
  // 만료 재료와 비조리 음료·간식은 레시피 재료로 고를 수 없다. 열 때 넘어온 기본 선택에 섞여 있어도 뺀다
  const pickable = ingredients.filter(isPickableIngredient);
  const pickableIds = new Set(pickable.map((item) => item.id));
  const selectedPickable = pickable.filter((item) => selected.has(item.id));
  const isAllSelected = pickable.length > 0 && selectedPickable.length === pickable.length;

  const isChecked = (id: number) => selected.has(id) && pickableIds.has(id);

  const toggleAll = () =>
    setSelected(isAllSelected ? new Set() : new Set(pickable.map((item) => item.id)));

  const toggle = (id: number) =>
    setSelected((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });

  return {
    pickableCount: pickable.length,
    selectedIds: selectedPickable.map((item) => item.id),
    isAllSelected,
    isChecked,
    toggleAll,
    toggle,
  };
}
