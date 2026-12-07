// 레시피 사용 후 재료 차감(p4.1.1.2) 값. API 31(GET /user/recipes/{id}/cook-preview) 응답을 화면 값으로 바꾼다.
// 레시피 재료와 같은 이름의 내 냉장고 재료(환산 가능한 행 우선, 여럿이면 소비기한 급한 것)를 서버가 짝지어 주며,
// 계량 환산표(#610)로 부피↔무게를 근사 환산한 양은 approximate=true로 내려온다.

import {
  type CategoryCode,
  formatAmount,
  type FridgeUnit,
  getCategoryImage,
} from "@/lib/ingredients";
import type { CookPreviewData } from "@/lib/queries/recipes";

/** 차감할 재료 한 줄. amount·unit은 냉장고 단위로 바꾼 레시피 양(남은 양까지). 바꿀 수 없으면 amount null(사용자가 정함) */
export type CookItem = {
  ingredientId: number;
  name: string;
  categoryCode?: CategoryCode;
  imageUrl: string;
  amount: number | null;
  unit: FridgeUnit;
  remainingAmount: number;
  /** 재료 계량 환산표(#610)로 부피↔무게를 근사 환산한 양인지 여부 */
  approximate?: boolean;
};

export type CookPreview = { items: CookItem[] };

/** API 31 응답을 재료 차감 화면 값으로 바꾼다(amount가 null·undefined이면 단위 종류 불일치 그대로 null 유지) */
export function toCookPreview(data: CookPreviewData): CookPreview {
  return {
    items: data.items.map((item) => ({
      ingredientId: item.ingredientId,
      name: item.name,
      categoryCode: item.categoryCode,
      imageUrl: item.imageUrl,
      amount: item.amount ?? null,
      unit: item.unit,
      remainingAmount: item.remainingAmount,
      approximate: item.approximate ?? false,
    })),
  };
}

/** 차감할 양 표시. 양을 아직 모르면 "—", 계량 환산표 근사값이면 앞에 "약 "을 붙인다 */
export function formatCookAmount(item: CookItem): string {
  if (item.amount === null) return "—";
  const formatted = formatAmount(item.amount, item.unit);
  return item.approximate ? `약 ${formatted}` : formatted;
}

function sample(
  ingredientId: number,
  name: string,
  category: CategoryCode,
  amount: number,
  unit: FridgeUnit,
  remainingAmount: number,
  imageUrl?: string,
): CookItem {
  return {
    ingredientId,
    name,
    categoryCode: category,
    // 서버처럼 냉장고 재료에 저장한 그림이 있으면 그 그림, 없으면 카테고리 그림
    imageUrl: imageUrl ?? getCategoryImage(category),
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
    sample(13, "굴소스", "SEASONING", 50, "ML", 300, "/images/ingredients/oyster_sauce.webp"),
  ],
};
