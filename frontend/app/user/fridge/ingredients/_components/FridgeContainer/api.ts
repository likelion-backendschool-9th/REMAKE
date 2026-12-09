import { api, unwrap } from "@/api/client";
import type {
  ConsumeIngredientBody,
  ConsumeIngredientData,
  FridgeSummaryData,
} from "@/api/ingredients";

// 냉장고 화면(FridgeContainer)만 보내는 요청. 목록(API 12)은 레시피 만들기와 같이 써서 app/_api/ingredients.ts에 있다.

/** 전체·소비기한 단계별 개수(API 11). 거르기와 상관없이 전체 기준이다 */
export async function fetchIngredientSummary(): Promise<FridgeSummaryData> {
  return unwrap(await api.GET("/api/v1/user/ingredients/summary"));
}

/**
 * 재료 사용·폐기(API 18). 남은 양에서 amount를 빼고, 0이 되면 서버가 재료를 지운다(deleted).
 * 어느 재료인지는 누를 때 정하므로 id를 같이 받는다
 */
export async function consumeIngredient({
  id,
  ...body
}: ConsumeIngredientBody & { id: number }): Promise<ConsumeIngredientData> {
  return unwrap(
    await api.POST("/api/v1/user/ingredients/{id}/consume", {
      params: { path: { id } },
      body,
    }),
  );
}
