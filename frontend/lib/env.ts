export const env = {
  isDev: process.env.NODE_ENV === "development",
  apiBaseUrl: process.env.NEXT_PUBLIC_API_BASE_URL ?? "http://localhost:8080",
  apiMocking: process.env.NEXT_PUBLIC_API_MOCKING === "true",
  vapidPublicKey: process.env.NEXT_PUBLIC_VAPID_PUBLIC_KEY ?? "",
  /** 앱 버전(X-App-Version 헤더). next.config.ts가 빌드 때 package.json version으로 채운다 */
  appVersion: process.env.NEXT_PUBLIC_APP_VERSION ?? "0.0.0",
} as const;
