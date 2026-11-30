import createClient from "openapi-fetch";

import { env } from "@/lib/env";

import type { AdminPaths } from "./admin-paths";
import { createApiFetch } from "./fetch";
import type { paths } from "./schema";

// 모든 API 호출은 이 클라이언트로 한다(blueprint §5). 쿠키 인증이라 credentials: "include".
// 타임아웃·401 refresh 처리는 ./fetch.ts, 오류 모양은 ./errors.ts(unwrap, ApiError).
// AdminPaths는 모니터링 API가 schema.d.ts에 들어가기 전까지의 임시 경로다.
export const api = createClient<paths & AdminPaths>({
  baseUrl: env.apiBaseUrl,
  credentials: "include",
  fetch: createApiFetch(),
});

export { ApiError, isApiError, unwrap } from "./errors";
export { createApiFetch, setAuthFailureHandler, TIMEOUT_MS } from "./fetch";
