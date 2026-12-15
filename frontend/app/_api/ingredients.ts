// 냉장고 재료 공용 모듈(API 11~18). 냉장고 화면, 재료 추가·수정 화면, 레시피 만들기(재료 고르기),
// 영수증 등록이 같이 쓰는 타입·쿼리 키·요청 함수·캐시 무효화를 둔다(React를 쓰지 않음).
// 여러 화면이 쓰는 쿼리 훅은 app/_hooks/ingredients.ts, 한 화면만 쓰는 요청·훅은 그 화면 폴더의 api.ts·hook.ts에 있다.
// 목록·요약·상세의 status·dDay는 서버 값을 그대로 쓴다(표시는 app/_lib/format.ts formatDDay).
// 재료가 바뀌는 요청이 성공하면 목록·요약(추가·수정은 상세도)을 무효화한다. 삭제는 상세를 건드리지 않는다. 실패하면 건드리지 않는다.

import type { QueryClient } from "@tanstack/react-query";

import { api, unwrap } from "@/api/client";
import type { components } from "@/api/schema";

import { STALE_TIME } from "./cache-policy";

export type FridgeIngredientItem = components["schemas"]["FridgeIngredientResponse"];
export type FridgeIngredientListData = components["schemas"]["FridgeIngredientListResponse"];
export type FridgeSummaryData = components["schemas"]["FridgeSummaryResponse"];
export type IngredientDetailData = components["schemas"]["IngredientResponse"];
export type CreateIngredientBody = components["schemas"]["IngredientCreateRequest"];
export type UpdateIngredientBody = components["schemas"]["IngredientUpdateRequest"];
export type ConsumeIngredientBody = components["schemas"]["IngredientConsumeRequest"];
export type ConsumeIngredientData = components["schemas"]["IngredientConsumeResponse"];
export type IngredientUnitCategory = FridgeIngredientItem["categoryCode"] | null | undefined;
export type IngredientUnitData = components["schemas"]["IngredientUnitResponse"];

/** 목록 거르기(API 12). 모두 선택이고 없으면 전체 */
export type IngredientFilter = {
  status?: FridgeIngredientItem["status"];
  storage?: FridgeIngredientItem["storage"];
  categoryCode?: FridgeIngredientItem["categoryCode"];
};

export const ingredientKeys = {
  all: ["ingredients"] as const,
  categories: () => [...ingredientKeys.all, "categories"] as const,
  lists: () => [...ingredientKeys.all, "list"] as const,
  /** 거르기가 없으면 목록 전체 키(["ingredients", "list"])와 같다 */
  list: (filter?: IngredientFilter) =>
    filter && Object.values(filter).some(Boolean)
      ? ([...ingredientKeys.lists(), filter] as const)
      : ingredientKeys.lists(),
  summary: () => [...ingredientKeys.all, "summary"] as const,
  details: () => [...ingredientKeys.all, "detail"] as const,
  detail: (id: number) => [...ingredientKeys.details(), id] as const,
  /** 단위 조회(API 14) 캐시 전체 */
  units: () => [...ingredientKeys.all, "unit"] as const,
  unit: (name: string, categoryCode: IngredientUnitCategory) =>
    [...ingredientKeys.units(), name, categoryCode ?? null] as const,
};

/** 카테고리 기본 보관 기간은 서버의 기준 데이터를 캐시해 사용한다. */
export function fetchIngredientCategories(queryClient: QueryClient) {
  return queryClient.fetchQuery({
    queryKey: ingredientKeys.categories(),
    staleTime: STALE_TIME.static,
    queryFn: async () => unwrap(await api.GET("/api/v1/user/ingredient-categories")),
  });
}

/** 냉장고 재료 목록(API 12). 소비기한이 빠른 순이며 페이징이 없다 */
export async function fetchIngredients(
  filter?: IngredientFilter,
): Promise<FridgeIngredientListData> {
  return unwrap(await api.GET("/api/v1/user/ingredients", { params: { query: filter } }));
}

/** API 14 응답 전체를 이름·카테고리별로 캐시한다. 같은 이름·카테고리는 한동안 다시 묻지 않는다(사전은 거의 바뀌지 않음) */
export function fetchIngredientUnit(
  queryClient: QueryClient,
  name: string,
  categoryCode: IngredientUnitCategory,
): Promise<IngredientUnitData> {
  return queryClient.fetchQuery({
    queryKey: ingredientKeys.unit(name, categoryCode),
    queryFn: async () =>
      unwrap(
        await api.GET("/api/v1/user/ingredient-units", {
          params: { query: { name, ...(categoryCode ? { categoryCode } : {}) } },
        }),
      ),
    staleTime: STALE_TIME.static,
  });
}

/** 목록·요약을 다시 받게 한다. 단위 캐시(API 14)는 사전이 거의 바뀌지 않아 남겨 둔다 */
export function invalidateIngredientLists(queryClient: QueryClient) {
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: ingredientKeys.lists() }),
    queryClient.invalidateQueries({ queryKey: ingredientKeys.summary() }),
  ]);
}

/** 재료가 바뀐 뒤: 목록·요약에 더해 상세도 다시 받게 한다 */
export function invalidateIngredients(queryClient: QueryClient) {
  return Promise.all([
    invalidateIngredientLists(queryClient),
    queryClient.invalidateQueries({ queryKey: ingredientKeys.details() }),
  ]);
}
