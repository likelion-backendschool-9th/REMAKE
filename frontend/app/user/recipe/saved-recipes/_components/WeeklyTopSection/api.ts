import { api, unwrap } from "@/api/client";
import type { WeeklyTopData } from "@/api/shared-recipes";

/** 금주의 TOP 3(API 49 GET /user/shared-recipes/weekly-top) */
export async function fetchWeeklyTop(signal?: AbortSignal): Promise<WeeklyTopData> {
  return unwrap(await api.GET("/api/v1/user/shared-recipes/weekly-top", { signal }));
}
