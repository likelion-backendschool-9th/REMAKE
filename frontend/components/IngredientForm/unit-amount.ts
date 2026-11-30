import { firstAmount } from "@/lib/ingredient-form";
import type { FridgeUnit } from "@/lib/ingredients";

/** OCR 편집에서는 단위 조회만으로 미확정 수량을 채우지 않는다. */
export function amountAfterUnitLookup(
  amount: number,
  unit: FridgeUnit,
  changedUnit: boolean,
  resetAmountOnUnitChange: boolean,
): number {
  if (resetAmountOnUnitChange) return changedUnit ? 0 : amount;
  return amount > 0 ? amount : firstAmount(unit);
}
