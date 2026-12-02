// 프로필(API GET·PATCH /api/v1/user/profile). 가구원 수·재료 보충·알림 설정 등 여러 화면이 함께 쓴다.
// 온보딩 저장(API 4)도 프로필 값(가구원 수·제외 재료 수·onboardingCompleted)을 바꿔서 여기 둔다.
// 로그아웃(API 3)은 설정 화면에서 쓰고, 이벤트 큐·로그인 표시를 같이 정리한다.

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { api, unwrap } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";
import { flushEvents, setEventsAuthenticated, track } from "@/lib/events";

export type UserProfileData = components["schemas"]["ProfileResponse"];
export type OnboardingRequest = components["schemas"]["OnboardingRequest"];
export type UpdateProfileRequest = components["schemas"]["UpdateProfileRequest"];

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

/**
 * 프로필 부분 수정(API 6). 보낸 필드만 바꾼다.
 * 호출하는 쪽에서 E14 setting_changed를 보낸다(키·값이 화면마다 다름)
 */
export function useUpdateProfileMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (body: UpdateProfileRequest): Promise<UserProfileData> =>
      unwrap(await api.PATCH("/api/v1/user/profile", { body })),
    onSuccess: (data) => queryClient.setQueryData(profileKeys.all, data),
  });
}

/**
 * 로그아웃(API 3). E16 → 큐 비우기 → 로그인 표시 해제 → 로그아웃 → 캐시 비우기.
 * 이동은 호출하는 쪽에서 한다(설정은 로그인 화면, /test는 같은 화면 유지)
 */
export function useLogoutMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async () => {
      track("logout_confirmed");
      await flushEvents("logout").catch(() => undefined);
      setEventsAuthenticated(false);
      unwrap(await api.POST("/api/v1/user/auth/logout"));
    },
    onSuccess: () => {
      queryClient.clear();
    },
  });
}
