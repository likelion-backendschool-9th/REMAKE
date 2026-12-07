import { firstAmount, type IngredientDraft, type ResolvedUnit } from "@/lib/ingredient-form";
import type { FridgeUnit } from "@/lib/ingredients";

/**
 * 단위를 받은 뒤 수량을 어떻게 둘지.
 * - fill: 빈 수량을 단위 한 칸으로 채운다(영수증 재료 추가).
 * - keep: 수량을 그대로 둔다. 빈 수량은 빈 채로 두어 사용자가 수량 시트에서 쓴다(냉장고 재료 추가·수정).
 * - reset: OCR 편집. 단위 조회만으로 미확정 수량을 채우지 않고, 단위가 바뀌면 이전 숫자를 버린다.
 */
export type UnitAmountMode = "fill" | "keep" | "reset";

/**
 * replacesPickedUnit: 사전에 없는 재료에 수량 시트에서 고른 단위(예: 250ml)가 재료명·카테고리 변경으로 다른 서버 단위로
 * 바뀔 때. 숫자는 고른 단위로 쓴 것이라 어느 모드든 남기지 않는다(250ml가 250g이 되지 않게, #642).
 * 영수증 재료 추가(fill)는 다른 빈 수량처럼 단위 한 칸으로 다시 채운다
 */
export function amountAfterUnitLookup(
  amount: number,
  unit: FridgeUnit,
  changedUnit: boolean,
  mode: UnitAmountMode,
  replacesPickedUnit = false,
): number {
  if (replacesPickedUnit) return mode === "fill" ? firstAmount(unit) : 0;
  if (mode === "reset") return changedUnit ? 0 : amount;
  if (mode === "keep") return amount;
  return amount > 0 ? amount : firstAmount(unit);
}

/**
 * 수량 시트 칩으로 고른 단위. 사전에 없는 재료(DEFAULT)는 서버 단위가 늘 개(EA)라, 개가 아니면 사용자가 고른 것이다.
 * 따로 기억하지 않고 입력 값에서 바로 계산해, 밖에서 입력이 바뀌어도(단위 재확인, 다시 연 영수증 품목) 어긋나지 않는다(#641 리뷰)
 */
export function pickedUnitOf(
  draft: Pick<IngredientDraft, "unit" | "unitSource">,
): FridgeUnit | null {
  return draft.unitSource === "DEFAULT" && draft.unit !== null && draft.unit !== "EA"
    ? draft.unit
    : null;
}

/**
 * 단위를 다시 받은 뒤(API 14) 보일 단위·출처·수량.
 * - shownUnit: 다시 묻기 전에 보이던 단위(묻는 동안 단위를 비워도 기억해 둔 값), pickedUnit: 그 단위가 칩으로 고른 것이면 그 단위
 * - 다시 받아도 사전에 없는 재료(DEFAULT)면 고른 단위와 수량을 그대로 둔다. 카테고리를 나중에 골라도 250ml가 개로 돌아가지 않는다(#641 리뷰)
 * - 그 밖에는 보이던 단위와 비교해 amountAfterUnitLookup 규칙을 따른다. 고른 단위가 다른 사전 단위로 바뀌면 그 숫자는 버린다
 */
export function afterUnitLookup(
  amount: number,
  shownUnit: FridgeUnit | null,
  pickedUnit: FridgeUnit | null,
  resolved: ResolvedUnit,
  mode: UnitAmountMode,
): ResolvedUnit & { amount: number } {
  if (pickedUnit && resolved.unitSource === "DEFAULT") {
    return { unit: pickedUnit, unitSource: "DEFAULT", amount };
  }
  const changedUnit = shownUnit !== null && shownUnit !== resolved.unit;
  return {
    ...resolved,
    amount: amountAfterUnitLookup(
      amount,
      resolved.unit,
      changedUnit,
      mode,
      pickedUnit !== null && changedUnit,
    ),
  };
}
