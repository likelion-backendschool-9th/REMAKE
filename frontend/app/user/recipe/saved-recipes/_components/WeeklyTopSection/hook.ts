import { useEffect, useRef } from "react";

import { useQuery, useQueryClient } from "@tanstack/react-query";

import { STALE_TIME } from "@/api/cache-policy";
import { SERVER_WEEK_RECHECK_MS, sharedPhotoUrl, sharedRecipeKeys } from "@/api/shared-recipes";
import { useSharedRankingWeek } from "@/hooks/shared-recipes";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";

import { fetchWeeklyTop } from "./api";

/**
 * 금주의 TOP 3. 주 안에서는 5분 동안 다시 받지 않고, 주가 바뀌면 새 키로 처음부터 받는다.
 * TOP 3 응답에는 주차가 없어, 열린 화면에서 주가 바뀌면 30초 뒤 한 번 더 받아 기기 시계가 서버보다 조금 빠른 경우를 덮는다.
 */
function useWeeklyTopQuery() {
  const queryClient = useQueryClient();
  const week = useSharedRankingWeek();
  const previousWeek = useRef(week);
  useEffect(() => {
    if (!week) return;
    const changed = previousWeek.current !== null && previousWeek.current !== week;
    previousWeek.current = week;
    if (!changed) return;
    const timer = setTimeout(
      () => void queryClient.invalidateQueries({ queryKey: sharedRecipeKeys.weeklyTop(week) }),
      SERVER_WEEK_RECHECK_MS,
    );
    return () => clearTimeout(timer);
  }, [queryClient, week]);
  return useQuery({
    queryKey: sharedRecipeKeys.weeklyTop(week),
    enabled: week !== null,
    queryFn: ({ signal }) => fetchWeeklyTop(signal),
    staleTime: STALE_TIME.periodic,
    select: (data) => ({
      ...data,
      items: data.items.map((item) => ({ ...item, imageUrl: sharedPhotoUrl(item.imageUrl) })),
    }),
  });
}

/** 금주의 레시피(API 49)와 E52 ranking_viewed(top3)·E03 기록 */
export function useLiveWeeklyTopSection() {
  const query = useWeeklyTopQuery();
  const viewed = useRef(false);
  const trackedError = useRef<unknown>(null);
  useEffect(() => {
    if (!query.data || viewed.current) return;
    viewed.current = true;
    track("ranking_viewed", { ranking_view: "top3", ranking_sort: "popular", query_used: false });
  }, [query.data]);
  useEffect(() => {
    if (!query.error || trackedError.current === query.error) return;
    trackedError.current = query.error;
    trackErrorShown(query.error);
  }, [query.error]);
  return {
    items: query.data?.items,
    errorMessage: query.isError ? getErrorMessage(query.error) : undefined,
    retry: () => void query.refetch(),
    isFetching: query.isFetching,
  };
}
