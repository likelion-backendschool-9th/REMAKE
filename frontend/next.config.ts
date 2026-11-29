import type { NextConfig } from "next";

import { withSerwist } from "@serwist/turbopack";

import packageJson from "./package.json";

const nextConfig: NextConfig = {
  // 앱 버전(X-App-Version 헤더, 이벤트 app_version)은 package.json version을 빌드 때 넣는다(.env에 따로 넣지 않음)
  env: { NEXT_PUBLIC_APP_VERSION: packageJson.version },
  cacheComponents: true,
  partialPrefetching: true,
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
