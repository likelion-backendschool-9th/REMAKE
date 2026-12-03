import {
  type InfiniteData,
  type QueryClient,
  useInfiniteQuery,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";

import { api, unwrap } from "@/lib/api/client";
import { FIRST_PAGE, flattenPages, getNextPageParam, PAGE_SIZE } from "@/lib/api/paging";
import type { components } from "@/lib/api/schema";
import { env } from "@/lib/env";

import { cartKeys } from "./cart";
import { type RecipeDetailData, recipeKeys } from "./recipes";
import { deniedSharedRecipeAccess, type SharedRecipeAccess } from "./shared-recipe-access";

export type SharedRecipeData = components["schemas"]["SharedRecipeDetail"];
export type SharedReportReason = components["schemas"]["ReportSharedRecipeRequest"]["reason"];
type SharedRankingData = components["schemas"]["Ranking"];
type MySharedRecipesPage = components["schemas"]["PageResponseMySharedRecipeItem"];
export type MySharedRecipeItem = components["schemas"]["MySharedRecipeItem"];
export type SharedRankingSort = "popular" | "latest";
/** 랭킹은 정렬에 관계없이 10개씩 더 불러온다. */
const RANKING_PAGE_SIZE = 10;

/** 공유 사진도 로컬에서는 API 서버(8080), 운영에서는 같은 도메인으로 요청한다. */
function sharedPhotoUrl(imageUrl: string): string {
  return imageUrl.startsWith("/api/")
    ? `${env.apiBaseUrl.replace(/\/$/, "")}${imageUrl}`
    : imageUrl;
}

// 공개 랭킹·TOP 3·내 공유 글이 같은 목록 키 아래에 있다.
export const sharedRecipeKeys = {
  all: ["shared-recipes"] as const,
  lists: () => ["shared-recipes", "list"] as const,
  weeklyTop: () => [...sharedRecipeKeys.lists(), "weekly-top"] as const,
  ranking: (sort: SharedRankingSort, q: string) =>
    [...sharedRecipeKeys.lists(), "ranking", { sort, q }] as const,
  /** 내 공유 글. 목록 아래에 둬서 공유·수정·삭제 뒤 목록을 다시 받을 때 함께 다시 받는다 */
  mine: () => [...sharedRecipeKeys.lists(), "mine"] as const,
  details: () => ["shared-recipes", "detail"] as const,
  detail: (id: number) => ["shared-recipes", "detail", id] as const,
};

export function useWeeklyTopQuery() {
  return useQuery({
    queryKey: sharedRecipeKeys.weeklyTop(),
    queryFn: async ({ signal }) =>
      unwrap(await api.GET("/api/v1/user/shared-recipes/weekly-top", { signal })),
    staleTime: 5 * 60 * 1000,
    select: (data) => ({
      ...data,
      items: data.items.map((item) => ({ ...item, imageUrl: sharedPhotoUrl(item.imageUrl) })),
    }),
  });
}

/** 현재 page/size 계약을 사용한다. cursor 전환 검토는 #398에서 진행한다. */
export function useSharedRankingQuery(sort: SharedRankingSort, q: string) {
  return useInfiniteQuery({
    queryKey: sharedRecipeKeys.ranking(sort, q),
    initialPageParam: FIRST_PAGE,
    getNextPageParam,
    staleTime: 0,
    queryFn: async ({ pageParam, signal }): Promise<SharedRankingData> =>
      unwrap(
        await api.GET("/api/v1/user/shared-recipes/ranking", {
          params: {
            query: {
              sort,
              q,
              page: pageParam,
              size: RANKING_PAGE_SIZE,
            },
          },
          signal,
        }),
      ),
    select: (data) => ({
      weekLabel: data.pages[0].weekLabel,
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
}

/** 이미 숨김/접근 불가로 확인된 행·사진은 이전 공개 목록 캐시에서도 즉시 제거한다. */
function removeUnavailableSharedRecipe(queryClient: QueryClient, id: number) {
  queryClient.setQueryData<components["schemas"]["WeeklyTop"]>(
    sharedRecipeKeys.weeklyTop(),
    (prev) => (prev ? { ...prev, items: prev.items.filter((item) => item.id !== id) } : prev),
  );
  queryClient.setQueriesData<InfiniteData<SharedRankingData>>(
    { queryKey: [...sharedRecipeKeys.lists(), "ranking"] },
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
 * 내가 공유한 글(GET /user/shared-recipes/mine). 레시피 탭 저장 목록의 "공유한 글" 보기에서 쓴다.
 * 최신 공유순이고 삭제한 글은 빠진다. 운영자가 숨긴 글은 status=HIDDEN이고 제목이 없을 수 있다.
 */
export function useMySharedRecipesQuery(options?: { enabled?: boolean }) {
  return useInfiniteQuery({
    queryKey: sharedRecipeKeys.mine(),
    initialPageParam: FIRST_PAGE,
    getNextPageParam,
    enabled: options?.enabled ?? true,
    queryFn: async ({ pageParam, signal }): Promise<MySharedRecipesPage> =>
      unwrap(
        await api.GET("/api/v1/user/shared-recipes/mine", {
          params: { query: { page: pageParam, size: PAGE_SIZE } },
          signal,
        }),
      ),
    select: (data) => ({
      totalCount: data.pages[0]?.totalElements ?? 0,
      content: flattenPages(
        data.pages,
        (page) => page.content,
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
    staleTime: 0,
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

/** 하트·하단 버튼은 같은 저장 상태를 변경한다. 저장 취소 시 장바구니는 보존한다. */
export function useSharedRecipeSaveMutation(id: number) {
  const queryClient = useQueryClient();
  return useMutation({
    networkMode: "always",
    mutationFn: async (saved: boolean) => {
      const params = { path: { id } };
      return saved
        ? { ...unwrap(await api.PUT("/api/v1/user/shared-recipes/{id}/save", { params })) }
        : {
            ...unwrap(await api.DELETE("/api/v1/user/shared-recipes/{id}/save", { params })),
            cartAddedCount: 0,
          };
    },
    onError: (error) => {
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
      if (result.cartAddedCount > 0) void queryClient.invalidateQueries({ queryKey: cartKeys.all });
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
