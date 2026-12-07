// 소셜 인증(OAuth) 공통: 제공자 인증 화면 주소, 돌아오는 주소, 인증하는 동안 기억할 값(state·목적·돌아갈 주소).
// 로그인 화면은 로그인(#95)으로, 설정은 네이버 재인증으로 계정을 삭제할 때(#98) 인증을 시작한다.
// 돌아오는 화면(/public/auth/callback/{provider})이 남겨 둔 목적을 보고 로그인(API 1) 또는 계정 삭제(API 10)를 한다.
// 기억할 값은 이 탭의 sessionStorage에 두고, 돌아오면 한 번 꺼내 지운다.

import { env } from "@/lib/env";

export const SOCIAL_PROVIDERS = ["kakao", "naver", "google"] as const;
export type SocialProvider = (typeof SOCIAL_PROVIDERS)[number];

export function isSocialProvider(value: unknown): value is SocialProvider {
  return typeof value === "string" && (SOCIAL_PROVIDERS as readonly string[]).includes(value);
}

/** 인증을 시작한 까닭. 돌아오는 화면이 이것으로 할 일을 고른다 */
export type OAuthPurpose = "login" | "account-deletion";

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

export type PendingOAuth = {
  provider: SocialProvider;
  purpose: OAuthPurpose;
  state: string;
  /** 로그인 뒤 돌아갈 /user·/admin 주소(로그인 화면의 ?next=). 계정 삭제는 null */
  next: string | null;
  createdAt: number;
};

/** 제공자 콘솔에 등록하는 돌아오는 주소. 로컬·운영 모두 지금 주소(origin) 기준이다 */
export function callbackRedirectUri(provider: SocialProvider) {
  return `${window.location.origin}${CALLBACK_PATH}/${provider}`;
}

/**
 * 제공자 인증 화면 주소를 만들고 돌아왔을 때 확인할 state를 남긴다. 앱 키가 없거나 저장소를 못 쓰면 null.
 * state는 다른 사이트가 만든 code로 로그인시키는 것(CSRF)을 막고, 네이버는 토큰 교환에도 필요하다.
 * extraParams는 이번 인증에만 더 붙이는 값이다(예: 네이버 재인증 auth_type=reauthenticate).
 */
export function startOAuth(
  provider: SocialProvider,
  purpose: OAuthPurpose,
  next: string | null,
  extraParams: Record<string, string> = {},
): string | null {
  const clientId = env.oauthClientIds[provider];
  if (!clientId) return null;
  const pending: PendingOAuth = {
    provider,
    purpose,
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
    ...extraParams,
  });
  return `${AUTHORIZE_URL[provider]}?${params.toString()}`;
}

/** 남겨 둔 인증 정보를 꺼내고 지운다. 다른 제공자·다른 state·오래된 것이면 null */
export function takePendingOAuth(
  provider: SocialProvider,
  state: string | null,
): PendingOAuth | null {
  let raw: string | null = null;
  try {
    raw = sessionStorage.getItem(PENDING_KEY);
    sessionStorage.removeItem(PENDING_KEY);
  } catch {
    return null;
  }
  return parsePendingOAuth(raw, provider, state);
}

/** 남겨 둔 인증 정보를 지우지 않고 읽는다. 돌아오는 화면이 로그인하기 전에 기다리는 동안의 모양을 정할 때 쓴다 */
export function peekPendingOAuth(
  provider: SocialProvider,
  state: string | null,
): PendingOAuth | null {
  try {
    return parsePendingOAuth(sessionStorage.getItem(PENDING_KEY), provider, state);
  } catch {
    return null;
  }
}

function parsePendingOAuth(
  raw: string | null,
  provider: SocialProvider,
  state: string | null,
): PendingOAuth | null {
  if (!raw) return null;
  try {
    const pending = JSON.parse(raw) as Partial<PendingOAuth>;
    const fresh =
      typeof pending.createdAt === "number" && Date.now() - pending.createdAt < PENDING_TTL_MS;
    if (pending.provider !== provider || !state || pending.state !== state || !fresh) return null;
    return {
      provider,
      // 목적이 없는 값(이 변경 전에 남긴 것)은 로그인으로 본다
      purpose: pending.purpose === "account-deletion" ? "account-deletion" : "login",
      state,
      next: typeof pending.next === "string" ? pending.next : null,
      createdAt: pending.createdAt as number,
    };
  } catch {
    return null;
  }
}
