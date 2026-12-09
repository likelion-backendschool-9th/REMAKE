import { api, unwrap } from "@/api/client";
import type { ExcludedIngredientsData, ReplaceExcludedIngredientsRequest } from "@/api/profile";

// 알레르기 재료 제외 화면만 보내는 요청

/** 제외 재료 통째 바꾸기(API 8, PUT /user/excluded-ingredients). 0개여도 된다 */
export async function replaceExcludedIngredients(
  body: ReplaceExcludedIngredientsRequest,
): Promise<ExcludedIngredientsData> {
  return unwrap(await api.PUT("/api/v1/user/excluded-ingredients", { body }));
}
