// 남은 생성 횟수(API GET /api/v1/user/usage-quotas). 레시피는 오늘(KST), 식단표는 이번 달 기준이며 성공한 생성만 센다.
// 레시피 생성·다시 받기가 성공하면 app/_api/recipes.ts의 invalidateQuotaIfUsedUp이 이 캐시를 무효화한다(실패 시에는 건드리지 않음).
// 쿼리 훅은 여러 화면이 같이 써서 app/_hooks/usage-quotas.ts에 있다.

import { api, unwrap } from "@/api/client";
import type { components } from "@/api/schema";

export type UsageQuotaData = components["schemas"]["UsageQuotaResponse"];

export const usageQuotaKeys = {
  all: ["usage-quotas"] as const,
};

export async function fetchUsageQuotas(): Promise<UsageQuotaData> {
  return unwrap(await api.GET("/api/v1/user/usage-quotas"));
}
