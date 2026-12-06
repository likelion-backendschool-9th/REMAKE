// 계정 삭제(#98). 설정의 계정 삭제 모달, 인증번호 화면(p1.3.3), 네이버 재인증이 돌아오는 화면이 함께 쓴다.
// 카카오·구글: API 9(POST /user/account/deletion-code)로 이메일 인증번호를 받고 API 10에 { method: "EMAIL_CODE", code }.
// 네이버: 재인증(auth_type=reauthenticate) 뒤 돌아온 code로 API 10에 { method: "REAUTH", oauthCode, redirectUri, state }.
// 삭제 순서는 로그아웃(logout.ts)과 같다: 남은 이벤트를 로그인 쿠키가 있을 때 모두 보냄 → 로그인 표시 끄기 → 삭제 API.
// 삭제가 실패하면 쿠키가 남아 있으므로 로그인 표시를 되돌리고 오류를 던진다(화면이 알린다).
// 성공하면 서버가 쿠키를 지운다. 서비스 워커가 저장해 둔 API 응답("apis")도 지워 다음 사람이 오프라인에서 보지 못하게 한다.
// "최근 로그인" 말풍선도 지운다. 지운 계정의 제공자를 로그인 화면에서 권하지 않게 한다.
// 화면은 쿼리 캐시를 비우고 성공 토스트와 함께 로그인 화면으로 옮겨 간다(페이지를 새로 열면 토스트가 사라져 화면 이동으로 간다).

import { api, unwrap } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";
import { flushEvents, setEventsAuthenticated } from "@/lib/events";

import { startOAuth } from "./oauth";
import { setOnboardedLogin } from "./onboarded-login";
import { clearRecentProvider } from "./recent-provider";

export type AccountDeletionBody = components["schemas"]["AccountDeletionRequestBody"];

export const ACCOUNT_DELETION_PATH = "/user/setting/account-deletion";

/** 삭제에 성공하면 로그인 화면에 띄우는 성공 토스트 문구 */
export const ACCOUNT_DELETED_MESSAGE = "계정을 삭제했습니다";

const EXPIRES_AT_KEY = "remake.deletionCodeExpiresAt";
const API_RESPONSE_CACHE = "apis";

/**
 * 이메일로 인증번호를 보낸다(재전송도 같은 API). 만료 시각(ms)을 이 탭에 남기고 돌려준다.
 * 인증번호 화면은 이 값으로 남은 시간을 센다. 주소로 바로 들어오면 값이 없어 재전송부터 하게 된다
 */
export async function requestDeletionCode(): Promise<number> {
  const { expiresAt } = unwrap(await api.POST("/api/v1/user/account/deletion-code"));
  const expiresAtMs = Date.parse(expiresAt);
  try {
    sessionStorage.setItem(EXPIRES_AT_KEY, String(expiresAtMs));
  } catch {
    // 남기지 못하면 인증번호 화면의 타이머만 00:00으로 보인다. 번호는 이미 보냈다
  }
  return expiresAtMs;
}

/** 이 탭에서 마지막으로 받은 인증번호의 만료 시각(ms). 없으면 null */
export function readDeletionCodeExpiresAt(): number | null {
  try {
    const value = Number(sessionStorage.getItem(EXPIRES_AT_KEY));
    return Number.isFinite(value) && value > 0 ? value : null;
  } catch {
    return null;
  }
}

/** 네이버 재인증 화면 주소. 다시 로그인하게 하고(auth_type=reauthenticate) 돌아오면 계정 삭제를 한다. 앱 키·저장소가 없으면 null */
export function startNaverReauth(): string | null {
  return startOAuth("naver", "account-deletion", null, { auth_type: "reauthenticate" });
}

export async function deleteAccount(body: AccountDeletionBody): Promise<void> {
  // 이벤트 전송이 실패해도 삭제는 진행한다
  await flushEvents("logout").catch(() => undefined);
  setEventsAuthenticated(false);
  try {
    unwrap(await api.POST("/api/v1/user/account/deletion", { body }));
  } catch (error) {
    setEventsAuthenticated(true);
    throw error;
  }
  try {
    sessionStorage.removeItem(EXPIRES_AT_KEY);
  } catch {
    // 지우지 못해도 다음 발송 때 덮어쓴다
  }
  clearRecentProvider();
  setOnboardedLogin(false);
  if (typeof caches !== "undefined") {
    await caches.delete(API_RESPONSE_CACHE).catch(() => undefined);
  }
}
