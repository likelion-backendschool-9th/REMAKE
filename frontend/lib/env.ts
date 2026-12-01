export const env = {
  isDev: process.env.NODE_ENV === "development",
  apiBaseUrl: process.env.NEXT_PUBLIC_API_BASE_URL ?? "http://localhost:8080",
  apiMocking: process.env.NEXT_PUBLIC_API_MOCKING === "true",
  /** 앱 버전(X-App-Version 헤더). next.config.ts가 빌드 때 package.json version으로 채운다 */
  appVersion: process.env.NEXT_PUBLIC_APP_VERSION ?? "0.0.0",
  /**
   * 소셜 로그인 앱 키(클라이언트 ID, #95). 인증 화면 주소에 들어가 브라우저에 보이는 값이라 비밀이 아니다.
   * 시크릿은 백엔드(backend/.env)에만 둔다. 비어 있으면 그 제공자 버튼은 오류 토스트를 띄운다
   */
  oauthClientIds: {
    kakao: process.env.NEXT_PUBLIC_KAKAO_CLIENT_ID ?? "",
    naver: process.env.NEXT_PUBLIC_NAVER_CLIENT_ID ?? "",
    google: process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID ?? "",
  },
} as const;
