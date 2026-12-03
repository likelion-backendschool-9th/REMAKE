// 레시피 사용 후 재료 차감(p4.1.1.2) 값. API 31(GET /user/recipes/{id}/cook-preview) 응답을 화면 값으로 바꾼다.
// 레시피 재료와 같은 이름의 내 냉장고 재료(소비기한 급한 것)를 서버가 짝지어 주며, 다른 종류 단위는 자동 환산하지 않는다.

import {
  type CategoryCode,
  formatAmount,
  type FridgeUnit,
  getCategoryImage,
} from "@/lib/ingredients";
import type { CookPreviewData } from "@/lib/queries/recipes";

/** 차감할 재료 한 줄. amount·unit은 냉장고 단위로 바꾼 레시피 양(남은 양까지). 종류가 달라 못 바꾸면 amount null(사용자가 정함) */
export type CookItem = {
  ingredientId: number;
  name: string;
  imageUrl: string;
  amount: number | null;
  unit: FridgeUnit;
  remainingAmount: number;
};

export type CookPreview = { items: CookItem[] };

/** API 31 응답을 재료 차감 화면 값으로 바꾼다(amount가 null·undefined이면 단위 종류 불일치 그대로 null 유지) */
export function toCookPreview(data: CookPreviewData): CookPreview {
  return {
    items: data.items.map((item) => ({
      ingredientId: item.ingredientId,
      name: item.name,
      imageUrl: item.imageUrl,
      amount: item.amount ?? null,
      unit: item.unit,
      remainingAmount: item.remainingAmount,
    })),
  };
}

/** 차감할 양 표시. 양을 아직 모르면 "—" */
export function formatCookAmount(item: CookItem): string {
  return item.amount === null ? "—" : formatAmount(item.amount, item.unit);
}

/**
 * 레시피 재료 차감 전용 스테퍼 증감폭·최소값.
 * 냉장고 등록용 기본 step(g·ml 50, 개·단 1)보다 세밀하게 두어 간장 15ml·대파 0.2단 같은 소량 차감을 지원한다.
 */
export const COOK_UNIT_RULES: Record<FridgeUnit, { step: number; min: number }> = {
  G: { step: 5, min: 1 },
  KG: { step: 0.1, min: 0.1 },
  ML: { step: 5, min: 1 },
  L: { step: 0.1, min: 0.1 },
  EA: { step: 0.5, min: 0.1 },
  PACK: { step: 0.5, min: 0.1 },
  BUNCH: { step: 0.5, min: 0.1 },
  PIECE: { step: 0.5, min: 0.1 },
  SHEET: { step: 0.5, min: 0.1 },
};

/** 소수 셋째 자리 반올림(부동소수점 오차 제거, API numeric(10,3) 맞춤) */
export function roundCookAmount(value: number): number {
  return Math.round(value * 1000) / 1000;
}

/** 직접 입력 문자열을 유효한 차감 수량으로 파싱한다. 유효하지 않으면 null */
export function parseCookAmountInput(raw: string, min: number, max: number): number | null {
  const trimmed = raw.trim();
  if (!trimmed || !/^\d+(\.\d{0,3})?$/.test(trimmed)) return null;
  const parsed = roundCookAmount(Number(trimmed));
  if (!Number.isFinite(parsed) || parsed < min || parsed > max) return null;
  return parsed;
}

function sample(
  ingredientId: number,
  name: string,
  category: CategoryCode,
  amount: number,
  unit: FridgeUnit,
  remainingAmount: number,
): CookItem {
  return {
    ingredientId,
    name,
    imageUrl: getCategoryImage(category),
    amount,
    unit,
    remainingAmount,
  };
}

/** 미리보기용(피그마 p4.1.1.2 문구). 냉장고에 남은 양은 피그마 수량 수정 시트(쪽파 1단 빼면 2단 남음)에 맞춤 */
export const SAMPLE_COOK_PREVIEW: CookPreview = {
  items: [
    sample(11, "목살", "MEAT", 600, "G", 900),
    sample(12, "쪽파", "VEGETABLE", 1, "BUNCH", 3),
    sample(13, "굴소스", "SEASONING", 50, "ML", 300),
  ],
};
