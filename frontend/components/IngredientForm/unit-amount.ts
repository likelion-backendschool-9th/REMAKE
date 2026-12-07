import { firstAmount } from "@/lib/ingredient-form";
import type { FridgeUnit } from "@/lib/ingredients";

/**
 * 단위를 받은 뒤 수량을 어떻게 둘지.
 * - fill: 빈 수량을 단위 한 칸으로 채운다(영수증 재료 추가).
 * - keep: 수량을 그대로 둔다. 빈 수량은 빈 채로 두어 사용자가 수량 시트에서 쓴다(냉장고 재료 추가·수정).
 * - reset: OCR 편집. 단위 조회만으로 미확정 수량을 채우지 않고, 단위가 바뀌면 이전 숫자를 버린다.
 */
export type UnitAmountMode = "fill" | "keep" | "reset";

/**
 * replacesPickedUnit: 사전에 없는 재료에 수량 시트에서 고른 단위(예: 250ml)가 재료명·카테고리 변경으로 서버 단위(개)로
 * 돌아갈 때. 숫자는 고른 단위로 쓴 것이라 어느 모드든 남기지 않는다(250ml가 250개가 되지 않게, #642).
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
