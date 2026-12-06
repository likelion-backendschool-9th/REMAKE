// 내 레시피 상세(p4.1.1) 값. API 30(GET /user/recipes/{id}) 응답을 화면 값으로 바꾼다.

import type { RecipeDetailData } from "@/lib/queries/recipes";

import { type RecipeContent, SAMPLE_RECIPE_CONTENT } from "../../../_lib/recipe";

export type RecipeDetail = RecipeContent & {
  id: number;
  saved: boolean;
  favorite: boolean;
  /** 이번 주(월요일 시작)에 아직 공유하지 않음. false면 ⋮ "공유하기"를 막는다 */
  shareable: boolean;
};

/** 상세 응답(API 30)을 상세 화면 값으로 바꾼다 */
export function toRecipeDetail(data: RecipeDetailData): RecipeDetail {
  return {
    id: data.id,
    title: data.title,
    servings: data.servings,
    cookMinutes: data.cookMinutes,
    tips: data.tips ?? null,
    ingredients: data.ingredients.map(({ name, amount, unit, have }) => ({
      name,
      amount: amount ?? null,
      unit,
      // 응답 모양을 생성·다시 받기와 같이 써서 타입상 null이 올 수 있다(상세는 항상 값이 있음)
      have: have ?? undefined,
    })),
    steps: data.steps,
    saved: data.saved,
    favorite: data.favorite,
    shareable: data.shareable,
  };
}

/** 미리보기용(피그마 p4.1.1 문구) */
export const SAMPLE_RECIPE_DETAIL: RecipeDetail = {
  ...SAMPLE_RECIPE_CONTENT,
  id: 31,
  saved: true,
  favorite: false,
  shareable: true,
};
