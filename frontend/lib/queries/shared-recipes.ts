import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { api, isApiError, unwrap } from "@/lib/api/client";
import { FIRST_PAGE, flattenPages, getNextPageParam, PAGE_SIZE } from "@/lib/api/paging";
import type { components } from "@/lib/api/schema";
import { env } from "@/lib/env";

import { cartKeys } from "./cart";
import { type RecipeDetailData, recipeKeys } from "./recipes";

export type SharedRecipeData = components["schemas"]["SharedRecipeDetail"];
export type SharedReportReason = components["schemas"]["ReportSharedRecipeRequest"]["reason"];
type SharedRankingData = components["schemas"]["Ranking"];
export type SharedRankingSort = "popular" | "latest";
/** 인기순 화면·검색은 1~10위만 표시한다(2026-12-01 사용자 결정). */
export const POPULAR_RANKING_LIMIT = 10;

/** 공유 사진도 로컬에서는 API 서버(8080), 운영에서는 같은 도메인으로 요청한다. */
function sharedPhotoUrl(imageUrl: string): string {
  return imageUrl.startsWith("/api/")
    ? `${env.apiBaseUrl.replace(/\/$/, "")}${imageUrl}`
    : imageUrl;
}

// 랭킹(#113)·내 공유 글(#299)에서도 같은 목록 키를 사용한다.
export const sharedRecipeKeys = {
  all: ["shared-recipes"] as const,
  lists: () => ["shared-recipes", "list"] as const,
  weeklyTop: () => [...sharedRecipeKeys.lists(), "weekly-top"] as const,
  ranking: (sort: SharedRankingSort, q: string) =>
    [...sharedRecipeKeys.lists(), "ranking", { sort, q }] as const,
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
    getNextPageParam: (lastPage: SharedRankingData) =>
      sort === "popular" ? undefined : getNextPageParam(lastPage),
    staleTime: 0,
    gcTime: 0,
    queryFn: async ({ pageParam, signal }): Promise<SharedRankingData> =>
      unwrap(
        await api.GET("/api/v1/user/shared-recipes/ranking", {
          params: {
            query: {
              sort,
              q,
              page: pageParam,
              size: sort === "popular" ? POPULAR_RANKING_LIMIT : PAGE_SIZE,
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
          page.content
            .filter(
              (item) =>
                sort !== "popular" ||
                (item.rank != null && item.rank >= 1 && item.rank <= POPULAR_RANKING_LIMIT),
            )
            .map((item) => ({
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

export function useSharedRecipeQuery(id: number | null, options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: sharedRecipeKeys.detail(id ?? 0),
    queryFn: async ({ signal }): Promise<SharedRecipeData> =>
      unwrap(
        await api.GET("/api/v1/user/shared-recipes/{id}", {
          params: { path: { id: id ?? 0 } },
          signal,
        }),
      ),
    enabled: id !== null && (options?.enabled ?? true),
  });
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
      if (isApiError(error) && error.code === "SHARED_RECIPE_NOT_FOUND") {
        void queryClient.invalidateQueries({ queryKey: sharedRecipeKeys.detail(id) });
      }
    },
    onSuccess: async (result) => {
      await queryClient.cancelQueries({ queryKey: sharedRecipeKeys.detail(id) });
      queryClient.setQueryData<SharedRecipeData>(sharedRecipeKeys.detail(id), (prev) =>
        prev
          ? {
              ...prev,
              saved: result.saved,
              saveCount: result.saveCount,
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
      if (isApiError(error) && error.code === "SHARED_RECIPE_NOT_FOUND") {
        void queryClient.invalidateQueries({ queryKey: sharedRecipeKeys.detail(id) });
      }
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
