// 남은 생성 횟수 쿼리 훅. 식단표·식단표 생성·레시피 결과·레시피 홈·빠른 실행 버튼이 같이 쓴다.
// 쿼리 키·요청 함수는 app/_api/usage-quotas.ts에 있다.

import { useQuery } from "@tanstack/react-query";

import { fetchUsageQuotas, usageQuotaKeys } from "@/api/usage-quotas";

export function useUsageQuotasQuery(options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: usageQuotaKeys.all,
    queryFn: () => fetchUsageQuotas(),
    enabled: options?.enabled ?? true,
  });
}
