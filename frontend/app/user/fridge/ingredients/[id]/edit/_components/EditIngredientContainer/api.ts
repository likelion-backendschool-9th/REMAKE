import { api, unwrap } from "@/api/client";
import type { IngredientDetailData, UpdateIngredientBody } from "@/api/ingredients";

// 재료 수정 화면(EditIngredientContainer)만 보내는 요청(API 13·16·17).

/**
 * 재료 하나(API 13). 화면이 쓰는 상세 쿼리(hook.ts useIngredientQuery)와, 단위 변경으로 거절됐을 때 캐시를 거치지 않고
 * 지금 단위 규칙(unitFollowsName)과 수량을 고칠 수 있는지(amountEditable)만 다시 알 때(#607 리뷰) 같이 쓴다.
 * 직접 부를 때는 화면이 쓰는 상세 캐시를 바꾸지 않아, 입력과 견주는 기준(처음 받은 값)이 바뀌어 다른 기기의 변경을 덮어쓰는 일이 없다
 */
export async function fetchIngredientDetail(id: number): Promise<IngredientDetailData> {
  return unwrap(await api.GET("/api/v1/user/ingredients/{id}", { params: { path: { id } } }));
}

/**
 * 재료 수정(API 16). 바뀐 값만 보낸다. 사용·폐기 기록이 있는 재료의 수량 수정은 INVALID_INPUT으로 거절된다.
 * 화면 단위(confirmedUnit)가 수정 뒤 단위와 다르면 INVALID_INPUT(fieldErrors.confirmedUnit)으로 거절된다(#607)
 */
export async function updateIngredient(
  id: number,
  body: UpdateIngredientBody,
): Promise<IngredientDetailData> {
  return unwrap(
    await api.PATCH("/api/v1/user/ingredients/{id}", { params: { path: { id } }, body }),
  );
}

/** 재료 삭제(API 17). 사용·폐기 기록이 있어도 지울 수 있다 */
export async function deleteIngredient(id: number): Promise<void> {
  unwrap(await api.DELETE("/api/v1/user/ingredients/{id}", { params: { path: { id } } }));
}
