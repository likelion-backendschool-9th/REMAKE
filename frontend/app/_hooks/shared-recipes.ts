// 공유 레시피 쿼리 훅 중 여러 화면이 같이 쓰는 것(주 전환, 내 공유 글, 공유 글 상세).
// 타입·쿼리 키·요청 함수·캐시 정리는 app/_api/shared-recipes.ts에 있다.

import { useEffect } from "react";

import {
  type QueryClient,
  useInfiniteQuery,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";

import { STALE_TIME } from "@/api/cache-policy";
import { FIRST_PAGE, flattenPages, getNextPageParam } from "@/api/paging";
import { deniedSharedRecipeAccess, type SharedRecipeAccess } from "@/api/shared-recipe-access";
import {
  fetchMySharedRecipesPage,
  fetchSharedRecipe,
  type MySharedRecipeSort,
  removeUnavailableSharedRecipe,
  sharedPhotoUrl,
  type SharedRecipeData,
  sharedRecipeKeys,
} from "@/api/shared-recipes";
import { useKstWeek } from "@/hooks/useKstWeek";

/** 지난 주 키의 TOP 3·랭킹 캐시를 버린다. 진행 중인 요청은 취소돼 늦게 와도 새 주 화면에 쓰이지 않는다. */
function removePreviousWeekQueries(queryClient: QueryClient, week: string) {
  const isPreviousWeek = (key: readonly unknown[]) => {
    const params = key[3];
    return typeof params === "object" && params !== null && "week" in params
      ? params.week !== week
      : false;
  };
  for (const queryKey of [sharedRecipeKeys.weeklyTops(), sharedRecipeKeys.rankings()]) {
    const filters = {
      queryKey,
      predicate: (query: { queryKey: readonly unknown[] }) => isPreviousWeek(query.queryKey),
    };
    void queryClient.cancelQueries(filters);
    queryClient.removeQueries(filters);
  }
}

/** 주가 바뀌면 이전 주 캐시를 버린다. TOP 3(WeeklyTopSection)·랭킹(RankingContainer) 훅이 부른다. */
export function useSharedRankingWeek(): string | null {
  const queryClient = useQueryClient();
  const week = useKstWeek();
  useEffect(() => {
    if (week) removePreviousWeekQueries(queryClient, week);
  }, [queryClient, week]);
  return week;
}

/**
 * 내가 공유한 글(GET /user/shared-recipes/mine). 레시피 탭 저장 목록의 "공유한 글" 보기에서 쓴다.
 * 기본은 최신 공유순(SHARED_DESC), 오래된 순은 SHARED_ASC(#681). 삭제한 글은 빠지고, 운영자가 숨긴 글은 status=HIDDEN이고 제목이 없을 수 있다.
 */
export function useMySharedRecipesQuery(options?: {
  sort?: MySharedRecipeSort;
  enabled?: boolean;
}) {
  const sort = options?.sort ?? "SHARED_DESC";
  return useInfiniteQuery({
    queryKey: sharedRecipeKeys.mineList(sort),
    initialPageParam: FIRST_PAGE,
    getNextPageParam,
    enabled: options?.enabled ?? true,
    queryFn: ({ pageParam, signal }) => fetchMySharedRecipesPage({ sort, page: pageParam }, signal),
    // 사진은 나의 레시피(설정) 공유 탭 카드에서 그린다. 운영자가 숨긴 글은 imageUrl이 null이다
    select: (data) => ({
      totalCount: data.pages[0]?.totalElements ?? 0,
      content: flattenPages(
        data.pages,
        (page) =>
          page.content.map((item) =>
            item.imageUrl ? { ...item, imageUrl: sharedPhotoUrl(item.imageUrl) } : item,
          ),
        (item) => item.id,
      ),
    }),
  });
}

/** 공유 글 상세. 숨김·삭제·접근 불가는 오류 대신 거절 상태로 받아 공개 목록에서도 뺀다 */
export function useSharedRecipeQuery(id: number | null, options?: { enabled?: boolean }) {
  const queryClient = useQueryClient();
  const query = useQuery({
    queryKey: sharedRecipeKeys.detail(id ?? 0),
    queryFn: async ({ signal }): Promise<SharedRecipeAccess<SharedRecipeData>> => {
      try {
        const recipe = await fetchSharedRecipe(id ?? 0, signal);
        return { state: "visible", recipe };
      } catch (error) {
        const denial = deniedSharedRecipeAccess(error);
        if (!denial) throw error;
        // 상세 자신은 재조회하지 않는다. 공개 목록만 갱신해 접근 거절 재조회 루프를 막는다.
        removeUnavailableSharedRecipe(queryClient, id ?? 0);
        return denial;
      }
    },
    enabled: id !== null && (options?.enabled ?? true),
    staleTime: STALE_TIME.realtime,
    gcTime: 0,
    refetchOnMount: "always",
  });
  // 재진입·권한 확인 중에는 캐시에 남은 이전 성공 내용을 그리지 않는다.
  const checked = query.isFetchedAfterMount && !query.isFetching ? query.data : undefined;
  const denial = checked && checked.state !== "visible" ? checked : undefined;
  return {
    ...query,
    data: !query.isError && checked?.state === "visible" ? checked.recipe : undefined,
    error: query.error ?? denial?.error ?? null,
    isError: query.isError || denial !== undefined,
    isHidden: denial?.state === "hidden",
    isChecking: !query.isError && checked === undefined,
  };
}
