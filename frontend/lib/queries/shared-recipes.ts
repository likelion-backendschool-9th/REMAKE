import { useEffect, useRef } from "react";

import {
  type InfiniteData,
  type QueryClient,
  useInfiniteQuery,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";

import { cartKeys } from "@/api/cart";
import { useKstWeek } from "@/hooks/useKstWeek";
import { api, unwrap } from "@/lib/api/client";
import { isApiError } from "@/lib/api/errors";
import { FIRST_PAGE, flattenPages, getNextPageParam, PAGE_SIZE } from "@/lib/api/paging";
import type { components } from "@/lib/api/schema";
import { env } from "@/lib/env";
import { scheduleServerWeekRecheck, weekStartDate } from "@/lib/kst-week";

import { STALE_TIME } from "./cache-policy";
import { type RecipeDetailData, recipeKeys } from "./recipes";
import { deniedSharedRecipeAccess, type SharedRecipeAccess } from "./shared-recipe-access";

export type SharedRecipeData = components["schemas"]["SharedRecipeDetail"];
export type SharedRecipeUpdateResult = components["schemas"]["UpdatedSharedRecipe"];
export type SharedReportReason = components["schemas"]["ReportSharedRecipeRequest"]["reason"];
type SharedRankingData = components["schemas"]["Ranking"];
type MySharedRecipesPage = components["schemas"]["PageResponseMySharedRecipeItem"];
export type MySharedRecipeItem = components["schemas"]["MySharedRecipeItem"];
export type MySharedRecipeSort = "SHARED_DESC" | "SHARED_ASC";
export type SharedRankingSort = "popular" | "latest";
/** 랭킹은 정렬에 관계없이 10개씩 더 불러온다. */
const RANKING_PAGE_SIZE = 10;
/**
 * 랭킹 화면을 열어 둔 동안 다시 받는 간격(#730, 사용자 결정 2026-12-09).
 * 순위 변동 기준이 매시간 정각이라 그대로 두면 처음 연 시각의 순위가 계속 보인다.
 */
const RANKING_REFETCH_INTERVAL = 10 * 60 * 1000;

/** 공유 사진도 로컬에서는 API 서버(8080), 운영에서는 같은 도메인으로 요청한다. */
function sharedPhotoUrl(imageUrl: string): string {
  return imageUrl.startsWith("/api/")
    ? `${env.apiBaseUrl.replace(/\/$/, "")}${imageUrl}`
    : imageUrl;
}

// 공개 랭킹·TOP 3·내 공유 글이 같은 목록 키 아래에 있다.
// TOP 3·랭킹 키에는 KST 주(월요일 날짜)를 넣어 주가 바뀌면 이전 주 캐시·페이지·커서를 쓰지 않는다(#730).
export const sharedRecipeKeys = {
  all: ["shared-recipes"] as const,
  lists: () => ["shared-recipes", "list"] as const,
  weeklyTops: () => [...sharedRecipeKeys.lists(), "weekly-top"] as const,
  weeklyTop: (week: string | null) => [...sharedRecipeKeys.weeklyTops(), { week }] as const,
  rankings: () => [...sharedRecipeKeys.lists(), "ranking"] as const,
  ranking: (sort: SharedRankingSort, q: string, week: string | null) =>
    [...sharedRecipeKeys.rankings(), { sort, q, week }] as const,
  /** 내 공유 글. 목록 아래에 둬서 공유·수정·삭제 뒤 목록을 다시 받을 때 함께 다시 받는다 */
  mine: () => [...sharedRecipeKeys.lists(), "mine"] as const,
  mineList: (sort: MySharedRecipeSort) => [...sharedRecipeKeys.mine(), { sort }] as const,
  details: () => ["shared-recipes", "detail"] as const,
  detail: (id: number) => ["shared-recipes", "detail", id] as const,
};

/** 주 전환 직후 서버가 아직 지난 주일 수 있어 다시 확인할 때까지 기다리는 시간 */
const SERVER_WEEK_RECHECK_MS = 30 * 1000;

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

/** 주가 바뀌면 이전 주 캐시를 버린다. TOP 3·랭킹 훅이 부른다. */
function useSharedRankingWeek(): string | null {
  const queryClient = useQueryClient();
  const week = useKstWeek();
  useEffect(() => {
    if (week) removePreviousWeekQueries(queryClient, week);
  }, [queryClient, week]);
  return week;
}

/**
 * 서버가 아직 지난 주를 돌려준 쿼리 키를 30초 뒤 한 번 다시 받는다(scheduleServerWeekRecheck).
 * 키별로 세고, 타이머가 실제로 돌았을 때만 끝난 것으로 적는다(PR #745 리뷰).
 */
function useServerWeekRecheck(
  key: string,
  week: string | null,
  serverWeek: string | undefined,
  refetch: () => unknown,
) {
  const done = useRef(new Set<string>());
  const latestRefetch = useRef(refetch);
  useEffect(() => {
    latestRefetch.current = refetch;
  });
  useEffect(
    () =>
      scheduleServerWeekRecheck(
        done.current,
        { key, week, serverWeek },
        () => void latestRefetch.current(),
        SERVER_WEEK_RECHECK_MS,
      ),
    [key, week, serverWeek],
  );
}

/**
 * 금주의 TOP 3. 주 안에서는 5분 동안 다시 받지 않고, 주가 바뀌면 새 키로 처음부터 받는다.
 * TOP 3 응답에는 주차가 없어, 열린 화면에서 주가 바뀌면 30초 뒤 한 번 더 받아 기기 시계가 서버보다 조금 빠른 경우를 덮는다.
 */
export function useWeeklyTopQuery() {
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
    queryFn: async ({ signal }) =>
      unwrap(await api.GET("/api/v1/user/shared-recipes/weekly-top", { signal })),
    staleTime: STALE_TIME.periodic,
    select: (data) => ({
      ...data,
      items: data.items.map((item) => ({ ...item, imageUrl: sharedPhotoUrl(item.imageUrl) })),
    }),
  });
}

/** cursor를 생략한 기존 BE와의 배포 호환을 위해서만 page를 사용한다. */
type RankingPageParam = { cursor: string; page?: never } | { page: number; cursor?: never };

/**
 * 인기순은 서버가 첫 조회의 순서·순위 변동(같은 주 최근 KST 정각 대비, #729)을 고정한다. 최신순은 공유 시각·ID 뒤에서 이어 받는다.
 * 주가 바뀌면 키가 바뀌어 이전 주 페이지·nextCursor를 버리고 첫 페이지부터 새로 받는다(#730).
 */
export function useSharedRankingQuery(sort: SharedRankingSort, q: string) {
  const queryClient = useQueryClient();
  const week = useSharedRankingWeek();
  const query = useInfiniteQuery({
    queryKey: sharedRecipeKeys.ranking(sort, q, week),
    enabled: week !== null,
    initialPageParam: { cursor: "" } as RankingPageParam,
    getNextPageParam: (lastPage: SharedRankingData): RankingPageParam | undefined => {
      if (!lastPage.hasNext) return undefined;
      // 구 BE는 nextCursor 필드 자체가 없다. 새 BE의 null은 목록 끝이다.
      if (lastPage.nextCursor === undefined) return { page: lastPage.page + 1 };
      return lastPage.nextCursor === null ? undefined : { cursor: lastPage.nextCursor };
    },
    staleTime: STALE_TIME.realtime,
    // 상세를 보는 동안에도 추가 조회한 페이지를 기본 gcTime(5분) 동안 보관한다(#742).
    // 복귀 시 목록 높이를 유지해 Next가 스크롤을 복원하게 하고, staleTime=0 재조회·무효화는 유지한다.
    // 화면이 보이는 동안만 10분마다 다시 받는다(백그라운드에서는 멈추고 복귀 시 다시 받는다).
    // 무한 쿼리 다시 받기는 빈 cursor로 새 첫 조회를 한 뒤 새 nextCursor로 펼쳐 둔 페이지 수만큼 다시 받으므로
    // 이전 조회의 행·커서와 섞이지 않고 펼친 길이는 유지된다.
    refetchInterval: RANKING_REFETCH_INTERVAL,
    queryFn: async ({ pageParam, signal }): Promise<SharedRankingData> =>
      unwrap(
        await api.GET("/api/v1/user/shared-recipes/ranking", {
          params: {
            query: {
              sort,
              q,
              ...pageParam,
              size: RANKING_PAGE_SIZE,
            },
          },
          signal,
        }),
      ),
    select: (data) => ({
      weekLabel: data.pages[0].weekLabel,
      // 구 BE 응답에는 없을 수 있다(nextCursor 누락 fallback과 같은 독립 배포 호환)
      weekStart: (data.pages[0].weekStart as string | undefined) ?? null,
      rankingAt: (data.pages[0].rankingAt as string | undefined) ?? null,
      rankBaselineAt: data.pages[0].rankBaselineAt ?? null,
      content: flattenPages(
        data.pages,
        (page) =>
          page.content.map((item) => ({
            ...item,
            imageUrl: sharedPhotoUrl(item.imageUrl),
            rank: item.rank ?? null,
            rankChange: item.rankChange ?? null,
          })),
        (item) => item.id,
      ),
    }),
  });
  // 구 BE(독립 배포 중 nextCursor가 없는 버전)는 weekStart도 없다. 그때는 재확인하지 않는다
  const weekStart = query.data?.weekStart;
  const serverWeek = weekStart ? weekStartDate(weekStart) : undefined;
  useServerWeekRecheck(
    JSON.stringify(sharedRecipeKeys.ranking(sort, q, week)),
    week,
    serverWeek,
    query.refetch,
  );
  // 이전 주·만료 커서는 INVALID_INPUT(#729). 처음부터 다시 받는다(기존 행과 합치지 않음).
  const needsRestart =
    query.isFetchNextPageError && isApiError(query.error) && query.error.code === "INVALID_INPUT";
  return {
    ...query,
    needsRestart,
    restart: () =>
      queryClient.resetQueries({ queryKey: sharedRecipeKeys.ranking(sort, q, week), exact: true }),
  };
}

/** 이미 숨김/접근 불가로 확인된 행·사진은 이전 공개 목록 캐시에서도 즉시 제거한다. */
function removeUnavailableSharedRecipe(queryClient: QueryClient, id: number) {
  queryClient.setQueriesData<components["schemas"]["WeeklyTop"]>(
    { queryKey: sharedRecipeKeys.weeklyTops() },
    (prev) => (prev ? { ...prev, items: prev.items.filter((item) => item.id !== id) } : prev),
  );
  queryClient.setQueriesData<InfiniteData<SharedRankingData>>(
    { queryKey: sharedRecipeKeys.rankings() },
    (prev) =>
      prev
        ? {
            ...prev,
            pages: prev.pages.map((page) => ({
              ...page,
              content: page.content.filter((item) => item.id !== id),
            })),
          }
        : prev,
  );
  void queryClient.invalidateQueries({ queryKey: sharedRecipeKeys.lists() });
}

/** 접근 거절 시 상세 내용과 공개 목록만 갱신한다. 원본·저장·장바구니는 제거하지 않는다. */
async function cacheSharedRecipeDenial(queryClient: QueryClient, id: number, error: unknown) {
  const denial = deniedSharedRecipeAccess(error);
  if (!denial) return;
  await queryClient.cancelQueries({ queryKey: sharedRecipeKeys.detail(id), exact: true });
  queryClient.setQueryData<SharedRecipeAccess<SharedRecipeData>>(
    sharedRecipeKeys.detail(id),
    denial,
  );
  removeUnavailableSharedRecipe(queryClient, id);
}

/**
 * 내 공유 글 목록에서 같은 원본 레시피 줄의 별을 맞춘다. 즐겨찾기(API 36·37)와 저장 취소(API 35)를 부르는
 * 훅(lib/queries/recipes.ts)이 요청마다 부른다. 원본을 저장하지 않은 줄(favorite=null)도 즐겨찾기를 켜면 저장되므로
 * 함께 맞추고(#671), 저장을 취소하면 null(원본이 저장 목록에 없음, 꺼진 별)로 되돌린다
 */
export function setMySharedRecipeFavorite(
  queryClient: QueryClient,
  recipeId: number,
  favorite: boolean | null,
) {
  queryClient.setQueriesData<InfiniteData<MySharedRecipesPage>>(
    { queryKey: sharedRecipeKeys.mine() },
    (prev) =>
      prev
        ? {
            ...prev,
            pages: prev.pages.map((page) => ({
              ...page,
              content: page.content.map((item) =>
                item.recipeId === recipeId ? { ...item, favorite } : item,
              ),
            })),
          }
        : prev,
  );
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
    queryFn: async ({ pageParam, signal }): Promise<MySharedRecipesPage> =>
      unwrap(
        await api.GET("/api/v1/user/shared-recipes/mine", {
          params: { query: { sort, page: pageParam, size: PAGE_SIZE } },
          signal,
        }),
      ),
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
export function useSharedRecipeQuery(id: number | null, options?: { enabled?: boolean }) {
  const queryClient = useQueryClient();
  const query = useQuery({
    queryKey: sharedRecipeKeys.detail(id ?? 0),
    queryFn: async ({ signal }): Promise<SharedRecipeAccess<SharedRecipeData>> => {
      try {
        const recipe = unwrap(
          await api.GET("/api/v1/user/shared-recipes/{id}", {
            params: { path: { id: id ?? 0 } },
            signal,
            cache: "no-store",
          }),
        );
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

export function usePublishSharedRecipeMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    networkMode: "always",
    gcTime: 0,
    mutationFn: async ({
      recipeId,
      title,
      image,
    }: {
      recipeId: number;
      title: string;
      image: File;
    }) =>
      unwrap(
        await api.POST("/api/v1/user/shared-recipes", {
          body: { payload: { recipeId, title }, image: image.name },
          bodySerializer: () => {
            const body = new FormData();
            body.set("image", image);
            body.set(
              "payload",
              new Blob([JSON.stringify({ recipeId, title })], { type: "application/json" }),
            );
            return body;
          },
        }),
      ),
    onSuccess: (_data, { recipeId }) => {
      queryClient.setQueryData<RecipeDetailData>(recipeKeys.detail(recipeId), (prev) =>
        prev ? { ...prev, shareable: false } : prev,
      );
      void queryClient.invalidateQueries({ queryKey: recipeKeys.detail(recipeId) });
      void queryClient.invalidateQueries({ queryKey: sharedRecipeKeys.lists() });
    },
  });
}

type SharedSaveState = Pick<SharedRecipeData, "saved" | "saveCount">;

/**
 * 보이는 공유 글 상세 캐시의 저장 상태·저장 수만 바꾸고, 바꾸기 전 값을 돌려준다(낙관적 업데이트 되돌리기용).
 * 상세가 없거나 숨김·삭제 상태면 아무것도 바꾸지 않는다.
 */
function patchSharedRecipeSave(
  queryClient: QueryClient,
  id: number,
  next: (recipe: SharedSaveState) => SharedSaveState,
): SharedSaveState | undefined {
  const key = sharedRecipeKeys.detail(id);
  const prev = queryClient.getQueryData<SharedRecipeAccess<SharedRecipeData>>(key);
  if (prev?.state !== "visible") return undefined;
  const patched: SharedRecipeAccess<SharedRecipeData> = {
    state: "visible",
    recipe: { ...prev.recipe, ...next(prev.recipe) },
  };
  queryClient.setQueryData(key, patched);
  return { saved: prev.recipe.saved, saveCount: prev.recipe.saveCount };
}

/**
 * 하트·하단 버튼은 같은 저장 상태를 변경한다. 저장하면 부족한 재료가 장바구니에 담기고,
 * 저장을 취소하면 서버가 그 레시피로 담긴 내 장바구니 행을 지운다(#558). 둘 다 장바구니 목록을 다시 받는다(#559).
 * 누르자마자 하트와 저장 수를 바꾸고(낙관적 업데이트), 실패하면 누르기 전 값으로 되돌린 뒤 접근 거절을 반영한다.
 */
export function useSharedRecipeSaveMutation(id: number) {
  const queryClient = useQueryClient();
  return useMutation({
    networkMode: "always",
    mutationFn: async (saved: boolean) => {
      const params = { path: { id } };
      return saved
        ? {
            ...unwrap(await api.PUT("/api/v1/user/shared-recipes/{id}/save", { params })),
            cartRemovedCount: 0,
          }
        : {
            ...unwrap(await api.DELETE("/api/v1/user/shared-recipes/{id}/save", { params })),
            cartAddedCount: 0,
          };
    },
    onMutate: async (saved) => {
      await queryClient.cancelQueries({ queryKey: sharedRecipeKeys.detail(id) });
      const previous = patchSharedRecipeSave(queryClient, id, (recipe) =>
        recipe.saved === saved
          ? recipe
          : { saved, saveCount: Math.max(0, recipe.saveCount + (saved ? 1 : -1)) },
      );
      return { previous };
    },
    onError: (error, _saved, context) => {
      const previous = context?.previous;
      if (previous) patchSharedRecipeSave(queryClient, id, () => previous);
      return cacheSharedRecipeDenial(queryClient, id, error);
    },
    onSuccess: async (result) => {
      await queryClient.cancelQueries({ queryKey: sharedRecipeKeys.detail(id) });
      queryClient.setQueryData<SharedRecipeAccess<SharedRecipeData>>(
        sharedRecipeKeys.detail(id),
        (prev) =>
          prev?.state === "visible"
            ? {
                ...prev,
                recipe: { ...prev.recipe, saved: result.saved, saveCount: result.saveCount },
              }
            : prev,
      );
      void queryClient.invalidateQueries({ queryKey: recipeKeys.all });
      void queryClient.invalidateQueries({ queryKey: sharedRecipeKeys.all });
      if (!result.saved || result.cartAddedCount > 0)
        void queryClient.invalidateQueries({ queryKey: cartKeys.all });
    },
  });
}

export function useReportSharedRecipeMutation(id: number) {
  const queryClient = useQueryClient();
  return useMutation({
    networkMode: "always",
    onError: (error) => {
      return cacheSharedRecipeDenial(queryClient, id, error);
    },
    mutationFn: async (reason: SharedReportReason): Promise<void> => {
      unwrap(
        await api.POST("/api/v1/user/shared-recipes/{id}/reports", {
          params: { path: { id } },
          body: { reason },
        }),
      );
    },
  });
}

/** 작성자 삭제(204). 공유 캐시 정리 후 원본 shareable을 다시 조회해 같은 주 재공유를 허용한다(#564). */
export function useDeleteSharedRecipeMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    networkMode: "always",
    gcTime: 0,
    mutationFn: async (id: number) => {
      unwrap(
        await api.DELETE("/api/v1/user/shared-recipes/{id}", {
          params: { path: { id } },
        }),
      );
    },
    onError: (error, id) => cacheSharedRecipeDenial(queryClient, id, error),
    onSuccess: async (_data, id) => {
      await queryClient.cancelQueries({ queryKey: sharedRecipeKeys.detail(id), exact: true });
      queryClient.removeQueries({ queryKey: sharedRecipeKeys.detail(id), exact: true });
      removeUnavailableSharedRecipe(queryClient, id);
      await queryClient.invalidateQueries({ queryKey: recipeKeys.all });
    },
  });
}

function patchSharedRecipeLists(
  queryClient: QueryClient,
  id: number,
  patch: Pick<SharedRecipeUpdateResult, "title" | "imageUrl">,
) {
  const imageUrl = sharedPhotoUrl(patch.imageUrl);
  queryClient.setQueriesData<components["schemas"]["WeeklyTop"]>(
    { queryKey: sharedRecipeKeys.weeklyTops() },
    (prev) =>
      prev
        ? {
            ...prev,
            items: prev.items.map((item) =>
              item.id === id ? { ...item, title: patch.title, imageUrl } : item,
            ),
          }
        : prev,
  );
  queryClient.setQueriesData<InfiniteData<SharedRankingData>>(
    { queryKey: sharedRecipeKeys.rankings() },
    (prev) =>
      prev
        ? {
            ...prev,
            pages: prev.pages.map((page) => ({
              ...page,
              content: page.content.map((item) =>
                item.id === id ? { ...item, title: patch.title, imageUrl } : item,
              ),
            })),
          }
        : prev,
  );
}

/** 작성자 수정(PATCH multipart). image가 null이면 사진을 유지한다. */
export function useUpdateSharedRecipeMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    networkMode: "always",
    gcTime: 0,
    mutationFn: async ({
      id,
      title,
      image,
    }: {
      id: number;
      title: string;
      image: File | null;
    }): Promise<SharedRecipeUpdateResult> =>
      unwrap(
        await api.PATCH("/api/v1/user/shared-recipes/{id}", {
          params: { path: { id } },
          body: {
            payload: { title },
            ...(image ? { image: image.name } : {}),
          },
          bodySerializer: () => {
            const body = new FormData();
            body.set(
              "payload",
              new Blob([JSON.stringify({ title })], { type: "application/json" }),
            );
            if (image) body.set("image", image);
            return body;
          },
        }),
      ),
    onError: (error, { id }) => cacheSharedRecipeDenial(queryClient, id, error),
    onSuccess: async (result, { id }) => {
      await queryClient.cancelQueries({ queryKey: sharedRecipeKeys.detail(id), exact: true });
      queryClient.setQueryData<SharedRecipeAccess<SharedRecipeData>>(
        sharedRecipeKeys.detail(id),
        (prev) =>
          prev?.state === "visible"
            ? {
                ...prev,
                recipe: {
                  ...prev.recipe,
                  title: result.title,
                  imageUrl: result.imageUrl,
                },
              }
            : prev,
      );
      patchSharedRecipeLists(queryClient, id, result);
      void queryClient.invalidateQueries({ queryKey: sharedRecipeKeys.detail(id), exact: true });
      void queryClient.invalidateQueries({ queryKey: sharedRecipeKeys.lists() });
    },
  });
}
