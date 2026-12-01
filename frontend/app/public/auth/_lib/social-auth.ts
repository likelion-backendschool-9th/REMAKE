// 소셜 로그인(#95): 제공자 인증 화면으로 보내고, 돌아온 code를 로그인 API(API 1)로 넘긴다.
// 흐름: 로그인 버튼 → 제공자 인증 화면(authorize) → /public/auth/callback/{provider}?code=&state= → API 1 → 온보딩·냉장고·원래 화면.
// 토큰은 서버가 HttpOnly 쿠키로 심고 화면은 저장하지 않는다(domain-rules 1).
// 인증 중에 기억할 값(state, 돌아갈 주소)은 이 탭의 sessionStorage에 두고, 돌아오면 한 번 꺼내 지운다.

import { api, unwrap } from "@/lib/api/client";
import { HOME_PATH, ONBOARDING_PATH } from "@/lib/auth/login-redirect";
import { env } from "@/lib/env";
import { getErrorMessage, getErrorMessageByCode } from "@/lib/error-messages";
import { setEventsAuthenticated } from "@/lib/events";

import { saveRecentProvider, type SocialProvider } from "./recent-provider";

const CALLBACK_PATH = "/public/auth/callback";
const PENDING_KEY = "remake.oauthPending";
/** 인증 화면에서 이보다 오래 머물다 돌아오면 다시 시작한다 */
const PENDING_TTL_MS = 10 * 60 * 1000;

const AUTHORIZE_URL: Record<SocialProvider, string> = {
  kakao: "https://kauth.kakao.com/oauth/authorize",
  naver: "https://nid.naver.com/oauth2.0/authorize",
  google: "https://accounts.google.com/o/oauth2/v2/auth",
};

/**
 * 제공자마다 더 붙이는 값. 구글은 사용자 번호(sub)·이메일만 받고(openid email), 여러 계정이면 고르게 한다.
 * 카카오 이메일 동의(탈퇴 인증번호용)와 네이버 받을 항목은 각 개발자 콘솔의 동의 항목에서 정한다
 */
const EXTRA_PARAMS: Record<SocialProvider, Record<string, string>> = {
  kakao: {},
  naver: {},
  google: { scope: "openid email", prompt: "select_account" },
};

type PendingLogin = {
  provider: SocialProvider;
  state: string;
  /** 로그인 뒤 돌아갈 /user·/admin 주소(로그인 화면의 ?next=) */
  next: string | null;
  createdAt: number;
};

/** 제공자 콘솔에 등록하는 돌아오는 주소. 로컬·운영 모두 지금 주소(origin) 기준이다 */
export function callbackRedirectUri(provider: SocialProvider) {
  return `${window.location.origin}${CALLBACK_PATH}/${provider}`;
}

/**
 * 제공자 인증 화면 주소를 만들고 돌아왔을 때 확인할 state를 남긴다. 앱 키가 없거나 저장소를 못 쓰면 null.
 * state는 다른 사이트가 만든 code로 로그인시키는 것(CSRF)을 막고, 네이버는 토큰 교환에도 필요하다
 */
export function startSocialLogin(provider: SocialProvider, next: string | null): string | null {
  const clientId = env.oauthClientIds[provider];
  if (!clientId) return null;
  const pending: PendingLogin = {
    provider,
    state: crypto.randomUUID(),
    next,
    createdAt: Date.now(),
  };
  try {
    sessionStorage.setItem(PENDING_KEY, JSON.stringify(pending));
  } catch {
    return null;
  }
  const params = new URLSearchParams({
    response_type: "code",
    client_id: clientId,
    redirect_uri: callbackRedirectUri(provider),
    state: pending.state,
    ...EXTRA_PARAMS[provider],
  });
  return `${AUTHORIZE_URL[provider]}?${params.toString()}`;
}

/** 남겨 둔 인증 정보를 꺼내고 지운다. 다른 제공자·다른 state·오래된 것이면 null */
function takePendingLogin(provider: SocialProvider, state: string | null): PendingLogin | null {
  let raw: string | null = null;
  try {
    raw = sessionStorage.getItem(PENDING_KEY);
    sessionStorage.removeItem(PENDING_KEY);
  } catch {
    return null;
  }
  if (!raw) return null;
  try {
    const pending = JSON.parse(raw) as Partial<PendingLogin>;
    const fresh =
      typeof pending.createdAt === "number" && Date.now() - pending.createdAt < PENDING_TTL_MS;
    if (pending.provider !== provider || !state || pending.state !== state || !fresh) return null;
    return {
      provider,
      state,
      next: typeof pending.next === "string" ? pending.next : null,
      createdAt: pending.createdAt as number,
    };
  } catch {
    return null;
  }
}

/** 로그인 화면으로 돌려보낼 때의 안내. 사용자가 취소한 것도 같은 문구다(errors.md OAUTH_FAILED) */
export type SocialLoginResult =
  { ok: true; path: string } | { ok: false; message: string; next: string | null };

/** 인증 화면에서 돌아온 값(주소의 code·state·error) */
export type SocialCallbackParams = {
  code: string | null;
  state: string | null;
  error: string | null;
};

let inflight: { key: string; promise: Promise<SocialLoginResult> } | null = null;

/**
 * 돌아온 code로 로그인한다(API 1). 같은 code로 두 번 불려도(개발 모드의 effect 두 번 실행) 요청은 한 번만 보낸다.
 * code는 한 번만 쓸 수 있어서, 두 번째 요청은 실패해 성공한 로그인을 실패로 보이게 한다.
 * 성공하면 이 제공자를 "최근 로그인"으로 남기고, 이벤트 전송을 로그인 상태로 바꾼다.
 */
export function completeSocialLogin(
  provider: SocialProvider,
  params: SocialCallbackParams,
): Promise<SocialLoginResult> {
  const key = `${provider}:${params.code ?? ""}:${params.state ?? ""}:${params.error ?? ""}`;
  if (inflight?.key === key) return inflight.promise;
  const promise = runSocialLogin(provider, params);
  inflight = { key, promise };
  return promise;
}

async function runSocialLogin(
  provider: SocialProvider,
  { code, state, error }: SocialCallbackParams,
): Promise<SocialLoginResult> {
  const failed = getErrorMessageByCode("OAUTH_FAILED");
  const pending = takePendingLogin(provider, state);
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
