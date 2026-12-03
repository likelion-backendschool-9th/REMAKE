// 로그인 화면으로 보내기와 로그인 뒤 돌아갈 주소(blueprint §5: 로그인이 풀리면 쿼리 캐시를 비우고
// /public/auth/login으로 이동, 로그인 후 원래 주소로 돌아옴). 돌아갈 주소는 로그인 화면 주소의 ?next=에 담는다.
// 소셜 로그인(#95)이 ?next=를 읽어 인증을 다녀온 뒤 돌아간다. /user·/admin 경로(PROTECTED_PATH)만 따른다(safeNextPath).

import type { QueryClient } from "@tanstack/react-query";

import { setEventsAuthenticated } from "@/lib/events";
import { stopMealPlanWatch } from "@/lib/meal-plan-generation-watch";
import { hasTestSession, TEST_PATH } from "@/lib/test-session";

export const LOGIN_PATH = "/public/auth/login";
/** 로그인 뒤 기본 화면(냉장고) */
export const HOME_PATH = "/user/fridge/ingredients";
/** 온보딩 첫 화면(가구원 수) */
export const ONBOARDING_PATH = "/user/onboarding/household";

const NEXT_PARAM = "next";
/** 로그인해야 쓰는 화면. 여기서만 로그인 화면으로 보낸다 */
const PROTECTED_PATH = /^\/(user|admin)(?=[/?#]|$)/;

let redirecting = false;

export function loginUrl(next: string | null): string {
  return next ? `${LOGIN_PATH}?${NEXT_PARAM}=${encodeURIComponent(next)}` : LOGIN_PATH;
}

/**
 * 로그인 화면 주소(search, 예: "?next=%2Fuser%2Ffridge")의 돌아갈 주소. 우리 앱의 /user·/admin 경로만 받는다.
 * 다른 사이트 주소(https://…, //…)나 공개 화면은 null이라 로그인 뒤 기본 화면으로 간다
 */
export function readNextPath(search: string): string | null {
  const next = new URLSearchParams(search).get(NEXT_PARAM);
  return next && PROTECTED_PATH.test(next) ? next : null;
}

/**
 * 로그인이 풀렸을 때(lib/api/fetch.ts setAuthFailureHandler) 부른다. 여러 요청이 함께 실패해도 한 번만 이동한다.
 * /user·/admin 화면에서만 이동한다. 스플래시(/)·테스트(/test)는 스스로 로그인 여부를 보고, /public/…은 이미 로그인 전 화면이다.
 * 이 기기에서 1·2차 테스트를 진행 중이면 소셜 로그인 화면 대신 /test(테스트 계정 로그인)로 보낸다.
 */
export function redirectToLogin(queryClient: QueryClient) {
  if (redirecting || typeof window === "undefined") return;
  const { pathname, search } = window.location;
  if (!PROTECTED_PATH.test(pathname)) return;
  redirecting = true;
  queryClient.clear();
  // 세션이 끝난 뒤 로그인 화면으로 갈 때 표시를 지운다. 남으면 떠날 때 큐를 먼저 빼 401로 유실될 수 있다
  setEventsAuthenticated(false);
  // 식단표 생성 감시도 지운다(다음 로그인 계정에 이전 결과 토스트가 뜨지 않게)
  stopMealPlanWatch();
  window.location.assign(hasTestSession() ? TEST_PATH : loginUrl(`${pathname}${search}`));
}
