import type { NextConfig } from "next";

import { withSerwist } from "@serwist/turbopack";

import packageJson from "./package.json";

const nextConfig: NextConfig = {
  // 앱 버전(X-App-Version 헤더, 이벤트 app_version)은 package.json version을 빌드 때 넣는다(.env에 따로 넣지 않음)
  env: { NEXT_PUBLIC_APP_VERSION: packageJson.version },
  cacheComponents: true,
  partialPrefetching: true,
  async headers() {
    return [
      {
        // 미리 받지 않는 Pretendard 묶음. CSS 이름에 내용 해시, woff2 폴더에 버전이 있어 바뀌면 주소가 바뀐다.
        // public 파일 기본값(max-age=0)이면 화면마다 다시 확인 요청을 보내므로 1년 캐시한다
        source: "/fonts/pretendard/:path*",
        headers: [{ key: "Cache-Control", value: "public, max-age=31536000, immutable" }],
      },
    ];
  },
  // nginx 뒤에서 Node 서버로 띄우기 위한 독립 실행 빌드
  output: "standalone",
  turbopack: {
    resolveAlias: {
      // MSW 워커는 브라우저에서만 로드하고, 서버 번들에서는 빈 모듈로 대체
      "@/mocks/browser": { browser: "./mocks/browser.ts", default: "./mocks/noop.ts" },
    },
  },
};

export default withSerwist(nextConfig);
