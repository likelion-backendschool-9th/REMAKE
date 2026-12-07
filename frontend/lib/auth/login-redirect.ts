// 로그인 화면으로 보내기와 로그인 뒤 돌아갈 주소(blueprint §5: 로그인이 풀리면 쿼리 캐시를 비우고
// /public/auth/login으로 이동, 로그인 후 원래 주소로 돌아옴). 돌아갈 주소는 로그인 화면 주소의 ?next=에 담는다.
// 소셜 로그인(#95)이 ?next=를 읽어 인증을 다녀온 뒤 돌아간다. /user·/admin 경로(PROTECTED_PATH)만 따른다(safeNextPath).
// 계정 정지(ACCOUNT_SUSPENDED, #548)는 ?suspended=1로 안내하고, 돌아갈 주소는 넣지 않는다(정지 중엔 보호 화면으로 돌아가도 막힘).

import type { QueryClient } from "@tanstack/react-query";

import { setEventsAuthenticated } from "@/lib/events";
import { stopMealPlanWatch } from "@/lib/meal-plan-generation-watch";
import { hasTestSession, TEST_PATH } from "@/lib/test-session";

import { clearSessionBestEffort } from "./logout";

export const LOGIN_PATH = "/public/auth/login";
/** 로그인 뒤 기본 화면(냉장고) */
export const HOME_PATH = "/user/fridge/ingredients";
/** 온보딩 첫 화면(가구원 수) */
export const ONBOARDING_PATH = "/user/onboarding/household";

const NEXT_PARAM = "next";
/** 계정 정지 안내 토스트를 로그인 화면에 띄울 때(#548). location.assign으로 메모리 flash가 사라지므로 쿼리로 넘긴다 */
export const SUSPENDED_PARAM = "suspended";
/** 로그인해야 쓰는 화면. 여기서만 로그인 화면으로 보낸다 */
const PROTECTED_PATH = /^\/(user|admin)(?=[/?#]|$)/;

let redirecting = false;

export type LoginRedirectOptions = {
  /** setAuthFailureHandler가 넘긴 code. ACCOUNT_SUSPENDED면 정지 안내·세션 정리 */
  reason?: string;
};

export function loginUrl(next: string | null, options?: { suspended?: boolean }): string {
  const params = new URLSearchParams();
  if (next) params.set(NEXT_PARAM, next);
  if (options?.suspended) params.set(SUSPENDED_PARAM, "1");
  const qs = params.toString();
  return qs ? `${LOGIN_PATH}?${qs}` : LOGIN_PATH;
}

/**
 * 로그인 화면 주소(search, 예: "?next=%2Fuser%2Ffridge")의 돌아갈 주소. 우리 앱의 /user·/admin 경로만 받는다.
 * 다른 사이트 주소(https://…, //…)나 공개 화면은 null이라 로그인 뒤 기본 화면으로 간다
 */
export function readNextPath(search: string): string | null {
  const next = new URLSearchParams(search).get(NEXT_PARAM);
  return next && PROTECTED_PATH.test(next) ? next : null;
}

/** 로그인 화면이 계정 정지 안내를 띄워야 하면 true(?suspended=1) */
export function readSuspendedNotice(search: string): boolean {
  return new URLSearchParams(search).get(SUSPENDED_PARAM) === "1";
}

/**
 * 로그인이 풀렸을 때(lib/api/fetch.ts setAuthFailureHandler) 부른다. 여러 요청이 함께 실패해도 한 번만 이동한다.
 * /user·/admin 화면에서만 이동한다. 스플래시(/)·테스트(/test)는 스스로 로그인 여부를 보고, /public/…은 이미 로그인 전 화면이다.
 * ACCOUNT_SUSPENDED(#548)도 같은 보호 화면에서만 보내며, 쿠키를 지운 뒤 정지 안내(?suspended=1)를 띄운다.
 * 스플래시의 프로필 조회 정지는 SplashContainer가 직접 처리한다(여기서 보내면 이동이 겹친다).
 * 이 기기에서 1·2차 테스트를 진행 중이면 소셜 로그인 화면 대신 /test로 보낸다. 로그인이 풀린 뒤라 서버에 계정을
 * 물을 수 없어 브라우저의 테스트 표시로 정한다. 표시는 소셜 로그인 성공 때 지운다(social-auth, #577).
 */
export function redirectToLogin(queryClient: QueryClient, options?: LoginRedirectOptions) {
  if (redirecting || typeof window === "undefined") return;
  const { pathname, search } = window.location;
  if (!PROTECTED_PATH.test(pathname)) return;
  redirecting = true;
  queryClient.clear();
  // 세션이 끝난 뒤 로그인 화면으로 갈 때 표시를 지운다. 남으면 떠날 때 큐를 먼저 빼 401로 유실될 수 있다
  setEventsAuthenticated(false);
  // 식단표 생성 감시도 지운다(다음 로그인 계정에 이전 결과 토스트가 뜨지 않게)
  stopMealPlanWatch();

  const suspended = options?.reason === "ACCOUNT_SUSPENDED";
  const go = () => {
    if (hasTestSession()) {
      window.location.assign(TEST_PATH);
      return;
    }
    if (suspended) {
      // 정지 중에는 돌아갈 주소를 넣지 않는다. 다시 로그인해도 막히고, 안내만 보여 준다
      window.location.assign(loginUrl(null, { suspended: true }));
      return;
    }
    window.location.assign(loginUrl(`${pathname}${search}`));
  };

  if (!suspended) {
    go();
    return;
  }
  // 로그아웃은 서버 허용 목록(#496)이라 정지 중에도 쿠키를 지울 수 있다. 실패해도 안내는 띄운다
  void clearSessionBestEffort().finally(go);
}
