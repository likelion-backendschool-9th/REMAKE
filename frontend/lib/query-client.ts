import { isServer, QueryClient } from "@tanstack/react-query";

import { isApiError, isTimeoutError } from "@/lib/api/errors";
import { STALE_TIME } from "@/lib/queries/cache-policy";

// 재시도(blueprint §5): 조회는 1번, 변경 요청은 하지 않는다.
// 조회도 사용자가 고칠 수 있는 오류(4xx: 입력·권한·없음·한도)는 다시 보내지 않는다. 네트워크·타임아웃·5xx만 1번.
function shouldRetryQuery(failureCount: number, error: unknown): boolean {
  if (failureCount >= 1) return false;
  if (isApiError(error) && error.status !== null && error.status < 500) return false;
  return true;
}

function makeQueryClient() {
  return new QueryClient({
    defaultOptions: {
      queries: {
        staleTime: STALE_TIME.default,
        retry: shouldRetryQuery,
        // 처음 불러오기가 시간 초과(다시 1번 보낸 뒤에도)로 끝나면 화면 대신 타임아웃 화면(app/error.tsx)을 보인다.
        // 이미 받은 값이 있으면(다시 불러오기 실패) 그 값을 그대로 보인다(errors.md 8번). 변경 요청은 각 화면이 안내한다
        throwOnError: (error, query) => isTimeoutError(error) && query.state.data === undefined,
      },
      mutations: {
        retry: 0,
      },
    },
  });
}

let browserQueryClient: QueryClient | undefined;

export function getQueryClient() {
  if (isServer) return makeQueryClient();
  browserQueryClient ??= makeQueryClient();
  return browserQueryClient;
}
