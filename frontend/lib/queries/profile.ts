// 프로필(API GET /api/v1/user/profile). 가구원 수·재료 보충 설정 등 여러 화면이 함께 쓴다.
// 온보딩 저장(API 4)도 프로필 값(가구원 수·제외 재료 수·onboardingCompleted)을 바꿔서 여기 둔다.

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { api, unwrap } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";

export type UserProfileData = components["schemas"]["ProfileResponse"];
export type OnboardingRequest = components["schemas"]["OnboardingRequest"];

export const profileKeys = {
  all: ["profile"] as const,
};

export function useProfileQuery(options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: profileKeys.all,
    queryFn: async (): Promise<UserProfileData> => unwrap(await api.GET("/api/v1/user/profile")),
    enabled: options?.enabled ?? true,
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
