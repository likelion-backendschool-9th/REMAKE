// 프로필(API GET /api/v1/user/profile). 가구원 수·재료 보충 설정 등 여러 화면이 함께 쓴다.
// 온보딩 저장(API 4)·제외 재료(API 7·8)도 프로필 값(가구원 수·제외 재료 수·onboardingCompleted)을 바꿔서 같은 키 아래 둔다.
// 여러 화면이 쓰는 쿼리 훅(프로필·설정 변경·제외 재료)은 app/_hooks/profile.ts에 있다.
// 온보딩 저장·제외 재료 저장은 한 화면만 보내서 그 컴포넌트 폴더(api.ts·hook.ts)에 있다.

import { api, unwrap } from "@/api/client";
import type { components } from "@/api/schema";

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

/** 프로필(API 5) */
export async function fetchProfile(): Promise<UserProfileData> {
  return unwrap(await api.GET("/api/v1/user/profile"));
}

/** 설정 변경(API 6, PATCH /user/profile). 가구원 수·재료 보충·알림 중 바뀐 값만 보낸다 */
export async function updateProfile(body: UpdateProfileRequest): Promise<UserProfileData> {
  return unwrap(await api.PATCH("/api/v1/user/profile", { body }));
}

/** 내 제외 재료 코드(API 7, GET /user/excluded-ingredients) */
export async function fetchExcludedIngredients(): Promise<ExcludedIngredientsData> {
  return unwrap(await api.GET("/api/v1/user/excluded-ingredients"));
}
