import { api, createApiFetch, TIMEOUT_MS, unwrap } from "@/api/client";
import type { RecipeDetailData, RegenerateRecipeVariables } from "@/api/recipes";

/** 다시 받기도 생성처럼 동기 응답(서버 최대 60초)이라 TIMEOUT_MS.ai(120초) fetch를 쓴다 */
const aiFetch = createApiFetch(TIMEOUT_MS.ai);

/** 같은 조건으로 레시피 다시 받기(API 29 POST /user/recipes/{id}/regenerate) */
export async function regenerateRecipe(
  variables: RegenerateRecipeVariables,
): Promise<RecipeDetailData> {
  return unwrap(
    await api.POST("/api/v1/user/recipes/{id}/regenerate", {
      params: { path: { id: variables.recipeId } },
      fetch: aiFetch,
      signal: variables.signal,
    }),
  );
}
