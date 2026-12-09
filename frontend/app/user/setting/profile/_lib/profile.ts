// 설정 화면 값. 모양은 API 5(GET /user/profile) 응답에서 화면이 쓰는 것만 따랐다.

import type { UserProfileData } from "@/lib/queries/profile";

export type Provider = UserProfileData["provider"];

export type Profile = Pick<
  UserProfileData,
  | "provider"
  | "plan"
  | "householdSize"
  | "excludedIngredientCount"
  | "recipeSupplementEnabled"
  | "notificationEnabled"
>;

/** 계정 카드의 로그인 방법. TEST는 1·2차 사용성 테스트 때 만든 계정이 서버에 남아 있어 둔다(새로 만들지 않음) */
export const PROVIDER_LABEL: Record<Provider, string> = {
  KAKAO: "카카오 로그인",
  NAVER: "네이버 로그인",
  GOOGLE: "구글 로그인",
  TEST: "테스트 계정",
};

/** 가구원 수. 온보딩 전(값 없음)이면 빈칸 */
export function formatHouseholdSize(householdSize: Profile["householdSize"]): string {
  return householdSize ? `${householdSize}명` : "";
}

/** 알레르기(제외 재료) 수. 0개면 "없음" */
export function formatExcludedCount(count: number): string {
  return count > 0 ? `${count}개` : "없음";
}

/** 마크업 확인용 값(피그마 p1.3-설정과 같음). 미리보기(app/dev)에서만 쓴다 */
export const SAMPLE_PROFILE: Profile = {
  provider: "KAKAO",
  plan: "BASIC",
  householdSize: 3,
  excludedIngredientCount: 2,
  recipeSupplementEnabled: false,
  notificationEnabled: true,
};

/** 구독 중인 회원(피그마 6419:7553, 프리미엄 이용권에 "해지하기"). 미리보기(app/dev)에서만 쓴다 */
export const SAMPLE_PREMIUM_PROFILE: Profile = { ...SAMPLE_PROFILE, plan: "PREMIUM" };
