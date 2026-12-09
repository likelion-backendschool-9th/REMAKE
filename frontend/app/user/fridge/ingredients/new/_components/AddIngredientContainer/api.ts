import { api, unwrap } from "@/api/client";
import type { CreateIngredientBody, IngredientDetailData } from "@/api/ingredients";

// 재료 추가 화면(AddIngredientContainer)만 보내는 요청.

/**
 * 재료 직접 추가(API 15). 단위 대신 화면이 보여 준 단위를 confirmedUnit으로 보내고, 서버가 정한 단위와 다르면
 * INVALID_INPUT(fieldErrors.confirmedUnit)으로 거절된다(#607). 저장된 단위는 응답의 unit을 쓴다
 */
export async function createIngredient(body: CreateIngredientBody): Promise<IngredientDetailData> {
  return unwrap(await api.POST("/api/v1/user/ingredients", { body }));
}
