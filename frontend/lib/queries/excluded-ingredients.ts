// 제외 재료(API 7·8). 설정 > 알레르기 재료 제외 화면에서 통째로 읽고 저장한다.

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import type { AllergenCode } from "@/lib/allergens";
import { ALLERGENS } from "@/lib/allergens";
import { api, unwrap } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";

import { profileKeys } from "./profile";

export type ExcludedIngredientsData = components["schemas"]["ExcludedIngredientsResponse"];

export const excludedIngredientKeys = {
  all: ["excluded-ingredients"] as const,
};

const ALLERGEN_CODE_SET = new Set<string>(ALLERGENS.map((item) => item.code));

export function isAllergenCode(value: string): value is AllergenCode {
  return ALLERGEN_CODE_SET.has(value);
}

export function useExcludedIngredientsQuery(options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: excludedIngredientKeys.all,
    queryFn: async (): Promise<AllergenCode[]> => {
      const data = unwrap(await api.GET("/api/v1/user/excluded-ingredients"));
      return data.allergenCodes.filter(isAllergenCode);
    },
    enabled: options?.enabled ?? true,
  });
}

/**
 * 제외 재료 통째 교체(API 8). 0개여도 저장된다.
 * 성공하면 제외 재료·프로필(개수) 캐시를 갱신한다. E15는 호출하는 쪽에서 보낸다
 */
export function useReplaceExcludedIngredientsMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (allergenCodes: AllergenCode[]): Promise<AllergenCode[]> => {
      const data = unwrap(
        await api.PUT("/api/v1/user/excluded-ingredients", { body: { allergenCodes } }),
      );
      return data.allergenCodes.filter(isAllergenCode);
    },
    onSuccess: (allergenCodes) => {
      queryClient.setQueryData(excludedIngredientKeys.all, allergenCodes);
      void queryClient.invalidateQueries({ queryKey: profileKeys.all });
    },
  });
}
