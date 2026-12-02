// 프로필(API GET /api/v1/user/profile). 가구원 수·재료 보충 설정 등 여러 화면이 함께 쓴다.
// 온보딩 저장(API 4)도 프로필 값(가구원 수·제외 재료 수·onboardingCompleted)을 바꿔서 여기 둔다.

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { api, unwrap } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";

export type UserProfileData = components["schemas"]["ProfileResponse"];
export type OnboardingRequest = components["schemas"]["OnboardingRequest"];
export type UpdateProfileRequest = components["schemas"]["UpdateProfileRequest"];
export type ExcludedIngredientsData = components["schemas"]["ExcludedIngredientsResponse"];
export type ReplaceExcludedIngredientsRequest =
  components["schemas"]["ReplaceExcludedIngredientsRequest"];

export const profileKeys = {
  all: ["profile"] as const,
  // 프로필 아래에 둬서 프로필을 다시 받을 때 함께 다시 받는다
  excludedIngredients: ["profile", "excluded-ingredients"] as const,
};

export function useProfileQuery(options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: profileKeys.all,
    queryFn: async (): Promise<UserProfileData> => unwrap(await api.GET("/api/v1/user/profile")),
    enabled: options?.enabled ?? true,
  });
}

/**
 * 설정 변경(API 6, PATCH /user/profile). 가구원 수·재료 보충·알림 중 바뀐 값만 보낸다.
 * 응답이 API 5와 같은 모양이라 그대로 프로필 캐시에 넣는다(다시 받지 않는다)
 */
export function useUpdateProfileMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (body: UpdateProfileRequest): Promise<UserProfileData> =>
      unwrap(await api.PATCH("/api/v1/user/profile", { body })),
    onSuccess: (profile) => queryClient.setQueryData(profileKeys.all, profile),
  });
}

/** 내 제외 재료 코드(API 7, GET /user/excluded-ingredients) */
export function useExcludedIngredientsQuery(options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: profileKeys.excludedIngredients,
    queryFn: async (): Promise<ExcludedIngredientsData> =>
      unwrap(await api.GET("/api/v1/user/excluded-ingredients")),
    enabled: options?.enabled ?? true,
  });
}

/**
 * 제외 재료 통째 바꾸기(API 8, PUT /user/excluded-ingredients). 0개여도 된다.
 * 응답 코드를 캐시에 넣고, 프로필의 제외 재료 수가 바뀌므로 프로필도 다시 받는다
 */
export function useReplaceExcludedIngredientsMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (body: ReplaceExcludedIngredientsRequest): Promise<ExcludedIngredientsData> =>
      unwrap(await api.PUT("/api/v1/user/excluded-ingredients", { body })),
    onSuccess: (data) => {
      queryClient.setQueryData(profileKeys.excludedIngredients, data);
      return queryClient.invalidateQueries({ queryKey: profileKeys.all, exact: true });
    },
  });
}

/**
 * 온보딩 저장(API 4, PUT /user/onboarding → 204). 가구원 수와 제외 재료 코드를 한 번에 보낸다. 0개여도 된다.
 * 성공하면 프로필을 다시 받아 둔다. 다음 화면이 바뀐 가구원 수·onboardingCompleted를 바로 보게 한다
 */
export function useCompleteOnboardingMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (body: OnboardingRequest) => {
      unwrap(await api.PUT("/api/v1/user/onboarding", { body }));
    },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: profileKeys.all }),
  });
}
