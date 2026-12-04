/// <reference lib="esnext" />
/// <reference lib="webworker" />
import { defaultCache } from "@serwist/turbopack/worker";
import type { PrecacheEntry, RuntimeCaching, SerwistGlobalConfig } from "serwist";
import { NetworkOnly, Serwist } from "serwist";

declare global {
  interface WorkerGlobalScope extends SerwistGlobalConfig {
    __SW_MANIFEST: (PrecacheEntry | string)[] | undefined;
  }
}

declare const self: ServiceWorkerGlobalScope;

/**
 * 백엔드 API(/api/)는 저장하지 않고 늘 네트워크로 보낸다(#188).
 * 기본 설정(defaultCache)은 같은 주소의 GET /api/*를 24시간 저장해 두고 오프라인·10초 지연 때 대신 보여 주는데,
 * 응답이 로그인한 사용자의 데이터라 로그아웃·계정 전환 뒤에도 앞 계정의 목록이 보일 수 있다.
 * 맨 앞에 두어 기본 규칙보다 먼저 맞춘다(처음 맞는 규칙 하나만 쓴다)
 */
const apiNetworkOnly: RuntimeCaching = {
  matcher: ({ sameOrigin, url: { pathname } }) => sameOrigin && pathname.startsWith("/api/"),
  handler: new NetworkOnly(),
};

const serwist = new Serwist({
  precacheEntries: self.__SW_MANIFEST,
  skipWaiting: true,
  clientsClaim: true,
  navigationPreload: true,
  runtimeCaching: [apiNetworkOnly, ...defaultCache],
  fallbacks: {
    entries: [
      {
        url: "/~offline",
        matcher: ({ request }) => request.destination === "document",
      },
    ],
  },
});

serwist.addEventListeners();
