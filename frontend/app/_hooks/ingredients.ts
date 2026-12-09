// 냉장고 재료 쿼리 훅 중 여러 화면이 같이 쓰는 것(API 12·14).
// 타입·쿼리 키·요청 함수는 app/_api/ingredients.ts에 있다.

import { keepPreviousData, useQuery, useQueryClient } from "@tanstack/react-query";

import {
  fetchIngredients,
  fetchIngredientUnit,
  type IngredientFilter,
  ingredientKeys,
  type IngredientUnitCategory,
} from "@/api/ingredients";
import type { ResolvedUnit } from "@/lib/ingredient-form";

/**
 * 냉장고 재료 목록(API 12). 냉장고 화면과 레시피 만들기(재료 고르기)가 쓴다.
 * 소비기한이 빠른 순이며 페이징이 없다. 거르기를 바꿀 때 이전 목록을 잠시 그대로 보인다
 */
export function useIngredientsQuery(options?: { enabled?: boolean; filter?: IngredientFilter }) {
  return useQuery({
    queryKey: ingredientKeys.list(options?.filter),
    queryFn: () => fetchIngredients(options?.filter),
    placeholderData: keepPreviousData,
    enabled: options?.enabled ?? true,
  });
}

/**
 * 재료명(과 카테고리)에 맞는 단위와 출처(API 14). 단위는 서버가 정하고, 출처가 DEFAULT(사전에 없어 기본값 개)일 때만
 * 처음 넣는 화면이 수량 시트에서 다른 단위를 고르게 한다(#642).
 * 화면이 입력할 때마다 부르므로 캐시에서 먼저 찾는다.
 */
export function useIngredientUnitResolver() {
  const queryClient = useQueryClient();
  return (name: string, categoryCode: IngredientUnitCategory): Promise<ResolvedUnit> =>
    fetchIngredientUnit(queryClient, name, categoryCode).then(({ unit, unitSource }) => ({
      unit,
      unitSource,
    }));
}

/**
 * 재료명이 사전과 정확히 같을 때의 재료 이미지(API 14 imageUrl, 등록하면 저장될 그림). 단위와 같은 캐시를 쓴다.
 * 사전에 없거나 묻기에 실패하면 undefined라 화면이 카테고리 이미지를 쓴다(getIngredientImage)
 */
export function useIngredientImageResolver() {
  const queryClient = useQueryClient();
  return (name: string, categoryCode: IngredientUnitCategory): Promise<string | undefined> =>
    fetchIngredientUnit(queryClient, name, categoryCode).then(
      ({ imageUrl }) => imageUrl ?? undefined,
      () => undefined,
    );
}

/**
 * 단위를 캐시 없이 서버에 다시 묻는다(API 14). 저장이 단위 변경으로 거절됐을 때 쓴다(#607):
 * 거절은 화면을 연 뒤 재료 사전이 바뀌었다는 뜻이라, 이 이름뿐 아니라 단위 캐시 전체를 지운다.
 * 캐시에 남은 옛 단위를 다시 쓰면 같은 이유로 또 거절된다(다른 이름·카테고리로 바꿔도 마찬가지)
 */
export function useFreshIngredientUnitResolver() {
  const queryClient = useQueryClient();
  const resolveUnit = useIngredientUnitResolver();
  return (name: string, categoryCode: IngredientUnitCategory) => {
    queryClient.removeQueries({ queryKey: ingredientKeys.units() });
    return resolveUnit(name, categoryCode);
  };
}
