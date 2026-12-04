import type { MetadataRoute } from "next";

/**
 * PWA·TWA 앱 정보. 아이콘은 피그마 디자인 시스템 > 앱 아이콘(6318:5953, 1024×1024, 흰 배경 + 로고 폭 780)에서
 * 만든 PNG다(#188). 흰 배경이 끝까지 차 있고 로고가 안전 영역(가운데 지름 80% 원) 안이라 마스커블도 같은 그림을 쓴다.
 * 아이폰 홈 화면 아이콘 app/apple-icon.png(180)와 브라우저 탭 아이콘 app/favicon.ico(16/32/48)도 같은 그림이고,
 * Next 파일 규칙으로 layout에 자동으로 붙는다.
 */
export default function manifest(): MetadataRoute.Manifest {
  return {
    // 앱 식별자와 범위를 정해 둔다. PWABuilder가 TWA(안드로이드 앱 com.newlecture.remake)를 만들 때 읽는다(#188)
    id: "/",
    name: "REMAKE",
    short_name: "REMAKE",
    description: "AI 기반 냉장고 식재료 관리 서비스",
    start_url: "/",
    scope: "/",
    display: "standalone",
    background_color: "#FFFFFF",
    theme_color: "#FFFFFF",
    lang: "ko",
    icons: [
      { src: "/icons/icon-192.png", sizes: "192x192", type: "image/png", purpose: "any" },
      { src: "/icons/icon-512.png", sizes: "512x512", type: "image/png", purpose: "any" },
      {
        src: "/icons/icon-maskable-512.png",
        sizes: "512x512",
        type: "image/png",
        purpose: "maskable",
      },
    ],
  };
}
