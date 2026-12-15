import { api, unwrap } from "@/api/client";
import type { OnboardingRequest } from "@/api/profile";

// 알레르기 선택(온보딩 2단계)만 보내는 요청

/** 온보딩 저장(API 4, PUT /user/onboarding → 204). 가구원 수와 제외 재료 코드를 한 번에 보낸다. 0개여도 된다 */
export async function completeOnboarding(body: OnboardingRequest): Promise<void> {
  unwrap(await api.PUT("/api/v1/user/onboarding", { body }));
}
