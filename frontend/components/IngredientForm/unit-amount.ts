import { firstAmount } from "@/lib/ingredient-form";
import type { FridgeUnit } from "@/lib/ingredients";

/**
 * 단위를 받은 뒤 수량을 어떻게 둘지.
 * - fill: 빈 수량을 단위 한 칸으로 채운다(영수증 재료 추가).
 * - keep: 수량을 그대로 둔다. 빈 수량은 빈 채로 두어 사용자가 수량 시트에서 쓴다(냉장고 재료 추가·수정).
 * - reset: OCR 편집. 단위 조회만으로 미확정 수량을 채우지 않고, 단위가 바뀌면 이전 숫자를 버린다.
 */
export type UnitAmountMode = "fill" | "keep" | "reset";

export function amountAfterUnitLookup(
  amount: number,
  unit: FridgeUnit,
  changedUnit: boolean,
  mode: UnitAmountMode,
): number {
  if (mode === "reset") return changedUnit ? 0 : amount;
  if (mode === "keep") return amount;
  return amount > 0 ? amount : firstAmount(unit);
}
