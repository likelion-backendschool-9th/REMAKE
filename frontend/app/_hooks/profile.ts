// 프로필 쿼리 훅 중 여러 화면이 같이 쓰는 것(API 5·6·7).
// 타입·쿼리 키·요청 함수는 app/_api/profile.ts에 있다.

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { fetchExcludedIngredients, fetchProfile, profileKeys, updateProfile } from "@/api/profile";

/** 프로필(API 5) */
export function useProfileQuery(options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: profileKeys.all,
    queryFn: () => fetchProfile(),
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
    mutationFn: updateProfile,
    onSuccess: (profile) => queryClient.setQueryData(profileKeys.all, profile),
  });
}

/** 내 제외 재료 코드(API 7, GET /user/excluded-ingredients) */
export function useExcludedIngredientsQuery(options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: profileKeys.excludedIngredients,
    queryFn: () => fetchExcludedIngredients(),
    enabled: options?.enabled ?? true,
  });
}
