import { api, createApiFetch, isApiError, TIMEOUT_MS, unwrap } from "@/api/client";
import { HOME_PATH, LOGIN_PATH, loginUrl, ONBOARDING_PATH } from "@/lib/auth/login-redirect";
import { clearSessionBestEffort } from "@/lib/auth/logout";
import { setOnboardedLogin } from "@/lib/auth/onboarded-login";

/** 로그인 여부(API 5 프로필)로 다음 화면을 정한다. 로그인 쿠키는 HttpOnly라 화면에서 읽지 못한다 */
export async function fetchSplashNextPath(): Promise<string> {
  try {
    // 정지 안내는 이 화면이 직접 보낸다. 공통 authFailureHandler는 /user·/admin만 옮겨서 겹치지 않게 끈다
    const profile = unwrap(
      await api.GET("/api/v1/user/profile", {
        fetch: createApiFetch(TIMEOUT_MS.default, { reportAuthFailure: false }),
      }),
    );
    // 다음 소셜 로그인 때 기다리는 동안 냉장고 스켈레톤을 보일지 정한다(로그인이 이어진 기기도 남긴다)
    setOnboardedLogin(profile.onboardingCompleted);
    return profile.onboardingCompleted ? HOME_PATH : ONBOARDING_PATH;
  } catch (error) {
    // 계정 정지(#548, AccountBanFilter 등): 쿠키를 지우고 로그인 화면에 정지 안내
    if (isApiError(error) && error.code === "ACCOUNT_SUSPENDED") {
      await clearSessionBestEffort();
      return loginUrl(null, { suspended: true });
    }
    // 로그인 없음·만료(refresh 실패)·네트워크 오류 모두 다시 로그인해야 한다
    return LOGIN_PATH;
  }
}
