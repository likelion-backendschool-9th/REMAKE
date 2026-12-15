// 지금 앱의 맥락: 플랫폼(TWA/PWA/WEB)·앱 버전·지금 화면 코드.
// 이벤트의 screen과, 모든 API 요청에 붙는 공통 헤더(api-summary "Client headers")에 쓴다.

import { env } from "@/lib/env";

import { type ScreenCode, screenFromPathname } from "./screens";

export type ClientPlatform = "TWA" | "PWA" | "WEB";

const TWA_KEY = "remake.events.twa";

let platform: ClientPlatform | null = null;

function rememberTwa(): boolean {
  try {
    if (sessionStorage.getItem(TWA_KEY) === "1") return true;
    // TWA(안드로이드 앱 껍데기)로 열면 처음 문서의 referrer가 android-app://패키지명 이다. 화면을 옮기면 사라지니 탭에 기억해 둔다
    if (!document.referrer.startsWith("android-app://")) return false;
    sessionStorage.setItem(TWA_KEY, "1");
    return true;
  } catch {
    return document.referrer.startsWith("android-app://");
  }
}

function detectPlatform(): ClientPlatform {
  if (rememberTwa()) return "TWA";
  const isIosStandalone = (navigator as Navigator & { standalone?: boolean }).standalone === true;
  const isStandalone = window.matchMedia?.("(display-mode: standalone)").matches || isIosStandalone;
  return isStandalone ? "PWA" : "WEB";
}

/** TWA: 안드로이드 앱, PWA: 홈 화면에 설치한 앱, WEB: 브라우저 */
export function getClientPlatform(): ClientPlatform {
  if (typeof window === "undefined") return "WEB";
  platform ??= detectPlatform();
  return platform;
}

// 열려 있는 모달·시트·화면 상태의 화면 코드. 가장 나중에 열린 것이 지금 화면이다(useScreen 훅이 넣고 뺀다)
const overlays: { id: number; screen: ScreenCode }[] = [];
let lastOverlayId = 0;

/** 주소가 없는 화면(모달·시트 등)을 지금 화면으로 올린다. 돌려준 함수를 부르면 내린다 */
export function pushScreenOverlay(screen: ScreenCode): () => void {
  const id = ++lastOverlayId;
  overlays.push({ id, screen });
  return () => {
    const index = overlays.findIndex((overlay) => overlay.id === id);
    if (index >= 0) overlays.splice(index, 1);
  };
}

/** 지금 화면 코드: 열린 모달·시트가 있으면 그것, 없으면 주소로 정한 화면. 화면 코드가 없는 주소면 null */
export function getCurrentScreen(): ScreenCode | null {
  const top = overlays.at(-1);
  if (top) return top.screen;
  if (typeof window === "undefined") return null;
  return screenFromPathname(window.location.pathname);
}

/** 모든 API 요청에 붙이는 헤더. 서버는 이 값으로 SERVER 이벤트의 platform·app_version·screen을 채운다 */
export function getClientHeaders(): Record<string, string> {
  const headers: Record<string, string> = {
    "X-Client-Platform": getClientPlatform(),
    "X-App-Version": env.appVersion,
  };
  const screen = getCurrentScreen();
  if (screen) headers["X-Screen"] = screen;
  return headers;
}
