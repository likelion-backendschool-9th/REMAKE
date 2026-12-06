// 소셜 로그인(#95): 제공자 인증 화면으로 보내고, 돌아온 code를 로그인 API(API 1)로 넘긴다.
// 흐름: 로그인 버튼 → 제공자 인증 화면(authorize) → /public/auth/callback/{provider}?code=&state= → API 1 → 온보딩·냉장고·원래 화면.
// 네이버 재인증으로 계정을 삭제할 때(#98)도 같은 주소로 돌아온다. 남겨 둔 목적이 account-deletion이면 API 10으로 삭제한다.
// 토큰은 서버가 HttpOnly 쿠키로 심고 화면은 저장하지 않는다(domain-rules 1).
// 인증 시작·돌아오는 주소·인증 중 기억할 값은 lib/auth/oauth.ts가 맡는다(설정 화면과 함께 쓴다).

import { api, unwrap } from "@/lib/api/client";
import { deleteAccount } from "@/lib/auth/account-deletion";
import { HOME_PATH, LOGIN_PATH, ONBOARDING_PATH } from "@/lib/auth/login-redirect";
import {
  callbackRedirectUri,
  peekPendingOAuth,
  type PendingOAuth,
  type SocialProvider,
  startOAuth,
  takePendingOAuth,
} from "@/lib/auth/oauth";
import { hasOnboardedLogin, setOnboardedLogin } from "@/lib/auth/onboarded-login";
import { saveRecentProvider } from "@/lib/auth/recent-provider";
import { getErrorMessage, getErrorMessageByCode } from "@/lib/error-messages";
import { setEventsAuthenticated } from "@/lib/events";
import { SETTINGS_HREF } from "@/lib/navigation";
import { clearTestSession } from "@/lib/test-session";

/** 로그인 인증 화면 주소. 앱 키가 없거나 저장소를 못 쓰면 null */
export function startSocialLogin(provider: SocialProvider, next: string | null): string | null {
  return startOAuth(provider, "login", next);
}

/**
 * 돌아오는 화면이 갈 곳. 실패 message가 null이면 알림 없이 돌아간다(재인증 취소).
 * returnTo가 있으면 그 화면으로, 없으면 로그인 화면(?next=)으로 돌아간다.
 * accountDeleted면 계정이 지워졌으니 로그인 화면(path)에 "계정을 삭제했습니다" 토스트를 띄운다.
 */
export type SocialLoginResult =
  | { ok: true; path: string; accountDeleted?: boolean }
  | { ok: false; message: string | null; next: string | null; returnTo?: string };

/** 인증 화면에서 돌아온 값(주소의 code·state·error) */
export type SocialCallbackParams = {
  code: string | null;
  state: string | null;
  error: string | null;
};

let inflight: { key: string; promise: Promise<SocialLoginResult> } | null = null;
let homeGuess: { key: string; value: boolean } | null = null;

function callbackKey(provider: SocialProvider, params: SocialCallbackParams) {
  return `${provider}:${params.code ?? ""}:${params.state ?? ""}:${params.error ?? ""}`;
}

/**
 * 로그인(API 1)을 마치면 냉장고로 바로 갈 것 같은지. 돌아오는 화면이 기다리는 동안 냉장고 스켈레톤을 보일지 정한다.
 * 이 기기에서 온보딩을 마친 계정이 로그인한 적 있고(onboarded-login), 돌아갈 주소(?next=) 없는 로그인일 때만 true.
 * 처음 로그인(온보딩으로 감)·원래 화면으로 돌아감·취소·네이버 재인증 계정 삭제는 false(스피너).
 * 남겨 둔 인증 정보는 로그인하며 지우므로, 처음 물을 때 정한 값을 같은 code 동안 그대로 돌려준다.
 * 화면이 묻는 때와 completeSocialLogin이 지우는 때의 순서와 상관없이 같은 답이 나온다.
 */
export function expectsHomeAfterLogin(
  provider: SocialProvider,
  params: SocialCallbackParams,
): boolean {
  const key = callbackKey(provider, params);
  if (homeGuess?.key !== key) {
    const { code, state, error } = params;
    const pending =
      error || !code || !hasOnboardedLogin() ? null : peekPendingOAuth(provider, state);
    homeGuess = {
      key,
      value: pending?.purpose === "login" && (pending.next ?? HOME_PATH) === HOME_PATH,
    };
  }
  return homeGuess.value;
}

/**
 * 돌아온 code로 로그인한다(API 1). 같은 code로 두 번 불려도(개발 모드의 effect 두 번 실행) 요청은 한 번만 보낸다.
 * code는 한 번만 쓸 수 있어서, 두 번째 요청은 실패해 성공한 로그인을 실패로 보이게 한다.
 * 성공하면 이 제공자를 "최근 로그인"으로 남기고, 이벤트 전송을 로그인 상태로 바꾼다.
 * 테스트 진행 표시도 지운다(#577). 남으면 이 계정도 로그인이 풀릴 때 /test로 가고 버그 신고 버튼이 보인다.
 * 네이버 재인증으로 시작한 것이면 로그인 대신 계정을 삭제한다(#98).
 */
export function completeSocialLogin(
  provider: SocialProvider,
  params: SocialCallbackParams,
): Promise<SocialLoginResult> {
  const key = callbackKey(provider, params);
  if (inflight?.key === key) return inflight.promise;
  // 남겨 둔 인증 정보를 지우기 전에 기다리는 모양을 정해 둔다
  expectsHomeAfterLogin(provider, params);
  const promise = runSocialCallback(provider, params);
  inflight = { key, promise };
  return promise;
}

async function runSocialCallback(
  provider: SocialProvider,
  params: SocialCallbackParams,
): Promise<SocialLoginResult> {
  const pending = takePendingOAuth(provider, params.state);
  if (pending?.purpose === "account-deletion") {
    return completeAccountDeletion(provider, pending, params);
  }
  return runSocialLogin(provider, pending, params);
}

async function runSocialLogin(
  provider: SocialProvider,
  pending: PendingOAuth | null,
  { code, error }: SocialCallbackParams,
): Promise<SocialLoginResult> {
  const failed = getErrorMessageByCode("OAUTH_FAILED");
  // 취소(access_denied)·제공자 오류는 code 없이 error로 온다. 서버를 부르지 않으므로 실패 이벤트(E10)도 남지 않는다
  if (error || !code || !pending) {
    return { ok: false, message: failed, next: pending?.next ?? null };
  }
  try {
    const { onboardingCompleted } = unwrap(
      await api.POST("/api/v1/public/auth/oauth/{provider}", {
        params: { path: { provider } },
        body: { code, redirectUri: callbackRedirectUri(provider), state: pending.state },
      }),
    );
    saveRecentProvider(provider);
    // 다음 로그인 때 기다리는 동안 냉장고 스켈레톤을 보일지 정한다(온보딩 전 계정이면 지운다)
    setOnboardedLogin(onboardingCompleted);
    // 테스터는 소셜 로그인을 하지 않으므로, 이 브라우저는 더 이상 테스트 중이 아니다(#577)
    clearTestSession();
    // 로그인 직후 첫 이동·새로고침에서도 떠날 때(keepalive) 이벤트 큐를 먼저 빼게 한다(테스트 계정 로그인과 같다)
    setEventsAuthenticated(true);
    return {
      ok: true,
      // 온보딩을 마치지 않았으면 돌아갈 주소보다 온보딩이 먼저다(domain-rules 1)
      path: onboardingCompleted ? (pending.next ?? HOME_PATH) : ONBOARDING_PATH,
    };
  } catch (apiError) {
    // OAUTH_FAILED(코드 만료·제공자 오류), ACCOUNT_SUSPENDED 등은 서버 문구 표 그대로
    return { ok: false, message: getErrorMessage(apiError), next: pending.next };
  }
}

/**
 * 네이버 재인증으로 돌아온 계정 삭제(API 10, REAUTH). 지금 로그인한 계정과 다른 네이버 계정이면
 * 서버가 REAUTH_ACCOUNT_MISMATCH로 거절하고 삭제하지 않는다. 취소하면 알림 없이 설정으로 돌아간다.
 */
async function completeAccountDeletion(
  provider: SocialProvider,
  pending: PendingOAuth,
  { code, error }: SocialCallbackParams,
): Promise<SocialLoginResult> {
  if (error || !code) {
    return { ok: false, message: null, next: null, returnTo: SETTINGS_HREF };
  }
  try {
    await deleteAccount({
      method: "REAUTH",
      oauthCode: code,
      redirectUri: callbackRedirectUri(provider),
      state: pending.state,
    });
    return { ok: true, path: LOGIN_PATH, accountDeleted: true };
  } catch (apiError) {
    return { ok: false, message: getErrorMessage(apiError), next: null, returnTo: SETTINGS_HREF };
  }
}
