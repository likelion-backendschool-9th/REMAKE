// 거의 모든 화면이 쓰는 묶음은 화면을 그리기 전에 받기 시작한다(next/font가 미리 받기 링크를 붙임)
import "./fonts/pretendard-preload";

import { preload } from "react-dom";
import type { Metadata, Viewport } from "next";

import { env } from "@/lib/env";
import { AppProviders } from "@/providers/app-providers";

import { DesktopQrPanel } from "./_components/DesktopQrPanel/DesktopQrPanel";
import { gmarketSans } from "./fonts/fonts";
import { PRETENDARD_CSS_HREF } from "./fonts/pretendard-css";

// 받는 동안 보이는 기기 글꼴의 폭·높이를 Pretendard에 맞춘다
import "./fonts/pretendard-fallback.css";
// 문서 스크롤바(OverlayScrollbars, lib/page-scrollbar)
import "overlayscrollbars/overlayscrollbars.css";
import "./globals.css";
import styles from "./layout.module.css";

const APP_NAME = "REMAKE";

// 본문 Pretendard 중 미리 받지 않는 묶음의 @font-face(약 40KB, blueprint §6)는 화면 그리기를 막지 않게 붙인다.
// 이 CSS를 import하면 다 받을 때까지 화면을 그리지 않는다(실제로 느린 4G·CPU 4배에서 FCP 약 0.4초).
// preload로 HTML을 읽자마자 받기 시작하고, 스크립트로 붙인 스타일시트는 그리기를 막지 않는다.
// preload는 react-dom의 preload()로 건다(JSX <link rel="preload">는 React가 앞으로 옮기고 제자리에도 한 번 더 그린다).
// 이 묶음의 글자는 원래도 글꼴 파일이 올 때까지 대체 글꼴로 보인다(font-display: swap).
const LOAD_PRETENDARD_CSS = `(function(){var l=document.createElement("link");l.rel="stylesheet";l.href=${JSON.stringify(PRETENDARD_CSS_HREF)};document.head.appendChild(l)})()`;
// 문구는 오픈 그래프 이미지·스플래시의 슬로건("당신에게 딱 맞춘 AI 냉장고 비서!")과 맞춘다
const SITE_TITLE = "리메이크 - 당신에게 딱 맞춘 AI 냉장고 비서!";
const SITE_DESCRIPTION = "당신에게 딱 맞춘 AI 냉장고 비서, 리메이크";
// 링크 미리보기(카카오톡·슬랙·X 등) 이미지. 피그마 '오픈 그래프'(6416:7376, 1200×630)를 수정 없이 내보낸 파일
const OG_IMAGE = "/images/og-image.jpg";

export const metadata: Metadata = {
  // 링크를 읽는 서비스는 절대 주소만 받으므로 og:image 같은 상대 경로를 이 주소 기준으로 바꾼다
  metadataBase: new URL(env.siteUrl),
  applicationName: APP_NAME,
  title: { default: SITE_TITLE, template: `%s | ${APP_NAME}` },
  description: SITE_DESCRIPTION,
  openGraph: {
    type: "website",
    locale: "ko_KR",
    title: SITE_TITLE,
    description: SITE_DESCRIPTION,
    images: [{ url: OG_IMAGE, width: 1200, height: 630, alt: SITE_TITLE }],
  },
  twitter: {
    card: "summary_large_image",
    title: SITE_TITLE,
    description: SITE_DESCRIPTION,
    images: [OG_IMAGE],
  },
  appleWebApp: { capable: true, statusBarStyle: "default", title: APP_NAME },
  formatDetection: { telephone: false },
};

export const viewport: Viewport = {
  themeColor: "#FFFFFF",
  width: "device-width",
  initialScale: 1,
  viewportFit: "cover",
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  preload(PRETENDARD_CSS_HREF, { as: "style" });
  return (
    // data-overlayscrollbars-initialize: 스크립트가 스크롤바를 바꾸기 전 잠깐 기본 스크롤바가 보였다 사라지는 깜빡임을 막는다
    // data-scroll-behavior: globals.css의 부드러운 스크롤을 화면 이동 때만 끈다(Next 16, 새 화면은 바로 맨 위에서 시작)
    <html
      lang="ko"
      className={gmarketSans.variable}
      data-overlayscrollbars-initialize=""
      data-scroll-behavior="smooth"
    >
      <head>
        <script dangerouslySetInnerHTML={{ __html: LOAD_PRETENDARD_CSS }} />
      </head>
      <body data-overlayscrollbars-initialize="">
        {/* 넓은 화면에서만 보이는 휴대폰으로 열기 안내. 화면 영역보다 앞에 둬서 화면 영역의 고정 요소·운영자 화면이 위에 그려진다 */}
        <DesktopQrPanel />
        <AppProviders>
          <div className={styles.shell}>{children}</div>
        </AppProviders>
      </body>
    </html>
  );
}
