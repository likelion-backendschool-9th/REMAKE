// "최근 로그인" 말풍선: 마지막으로 로그인에 성공한 제공자. 기기(localStorage)에 두고 로그아웃해도 남긴다(정책 "최근 로그인").
// 로그인 화면은 값을 읽어 보여 주고, 소셜 인증이 돌아오는 화면(callback)이 로그인 API(API 1) 성공 뒤에만 저장한다(#95).
// 개발 중 확인: 브라우저 콘솔에서 localStorage.setItem("remake.recentLoginProvider", "kakao") 후 새로 고침

export const SOCIAL_PROVIDERS = ["kakao", "naver", "google"] as const;
export type SocialProvider = (typeof SOCIAL_PROVIDERS)[number];

export const RECENT_PROVIDER_KEY = "remake.recentLoginProvider";

export function isSocialProvider(value: unknown): value is SocialProvider {
  return typeof value === "string" && (SOCIAL_PROVIDERS as readonly string[]).includes(value);
}

/** 로그인에 성공한 제공자를 남긴다. 저장소를 못 쓰면(사생활 보호 모드 등) 말풍선만 안 뜨고 로그인은 그대로 된다 */
export function saveRecentProvider(provider: SocialProvider) {
  try {
    localStorage.setItem(RECENT_PROVIDER_KEY, provider);
  } catch {
    // 남기지 못해도 로그인에는 영향이 없다
  }
}

/** useSyncExternalStore용. 저장소를 못 쓰거나 값이 이상하면 null(말풍선 없음) */
export function getRecentProvider(): SocialProvider | null {
  try {
    const value = localStorage.getItem(RECENT_PROVIDER_KEY);
    return isSocialProvider(value) ? value : null;
  } catch {
    return null;
  }
}

/** useSyncExternalStore용 구독. 다른 탭에서 바뀐 값도 받는다. */
export function subscribeRecentProvider(listener: () => void) {
  const handleStorage = (event: StorageEvent) => {
    if (event.key === RECENT_PROVIDER_KEY) listener();
  };
  window.addEventListener("storage", handleStorage);
  return () => window.removeEventListener("storage", handleStorage);
}
