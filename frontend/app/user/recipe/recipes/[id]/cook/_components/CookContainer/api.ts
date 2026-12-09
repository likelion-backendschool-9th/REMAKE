import { api, unwrap } from "@/api/client";
import type { CookPreviewData, CookRecipeVariables, CookResponseData } from "@/api/recipes";

/**
 * 요리 후 차감 미리보기(API 31 GET /user/recipes/{id}/cook-preview).
 * 레시피 재료와 짝지어진 내 냉장고 재료·차감 예정량(냉장고 단위, 단위 종류 불일치 시 null)을 돌려준다.
 */
export async function fetchCookPreview(recipeId: number): Promise<CookPreviewData> {
  return unwrap(
    await api.GET("/api/v1/user/recipes/{id}/cook-preview", {
      params: { path: { id: recipeId } },
    }),
  );
}

/** 선택 재료 차감·요리 완료(API 32 POST /user/recipes/{id}/cook) */
export async function cookRecipe(variables: CookRecipeVariables): Promise<CookResponseData> {
  return unwrap(
    await api.POST("/api/v1/user/recipes/{id}/cook", {
      params: { path: { id: variables.recipeId } },
      body: variables.body,
    }),
  );
}
