// 공유 레시피(랭킹·금주의 TOP 3·내 공유 글·상세·공유·수정·삭제·저장·신고)의 타입·쿼리 키·요청 함수·캐시 정리.
// 여러 화면이 같이 쓰는 쿼리 훅은 app/_hooks/shared-recipes.ts, 한 화면만 쓰는 요청은 그 화면의 api.ts에 있다.

import type { InfiniteData, QueryClient } from "@tanstack/react-query";

import { api, unwrap } from "@/api/client";
import { PAGE_SIZE } from "@/api/paging";
import type { components } from "@/api/schema";
import { env } from "@/lib/env";

import { deniedSharedRecipeAccess, type SharedRecipeAccess } from "./shared-recipe-access";

export type SharedRecipeData = components["schemas"]["SharedRecipeDetail"];
export type SharedRecipeUpdateResult = components["schemas"]["UpdatedSharedRecipe"];
export type SharedReportReason = components["schemas"]["ReportSharedRecipeRequest"]["reason"];
export type SharedRankingData = components["schemas"]["Ranking"];
export type WeeklyTopData = components["schemas"]["WeeklyTop"];
export type MySharedRecipesPage = components["schemas"]["PageResponseMySharedRecipeItem"];
export type MySharedRecipeItem = components["schemas"]["MySharedRecipeItem"];
export type MySharedRecipeSort = "SHARED_DESC" | "SHARED_ASC";
export type SharedRankingSort = "popular" | "latest";

/** 공유 사진도 로컬에서는 API 서버(8080), 운영에서는 같은 도메인으로 요청한다. */
export function sharedPhotoUrl(imageUrl: string): string {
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
export const SERVER_WEEK_RECHECK_MS = 30 * 1000;

// ===== 요청 =====

/** 내가 공유한 글 한 페이지(GET /user/shared-recipes/mine) */
export async function fetchMySharedRecipesPage(
  params: { sort: MySharedRecipeSort; page: number },
  signal?: AbortSignal,
): Promise<MySharedRecipesPage> {
  return unwrap(
    await api.GET("/api/v1/user/shared-recipes/mine", {
      params: { query: { sort: params.sort, page: params.page, size: PAGE_SIZE } },
      signal,
    }),
  );
}

/** 공유 글 상세(GET /user/shared-recipes/{id}). 권한·숨김 확인 때문에 브라우저 캐시를 쓰지 않는다 */
export async function fetchSharedRecipe(
  id: number,
  signal?: AbortSignal,
): Promise<SharedRecipeData> {
  return unwrap(
    await api.GET("/api/v1/user/shared-recipes/{id}", {
      params: { path: { id } },
      signal,
      cache: "no-store",
    }),
  );
}

// ===== 캐시 =====

/** 이미 숨김/접근 불가로 확인된 행·사진은 이전 공개 목록 캐시에서도 즉시 제거한다. */
export function removeUnavailableSharedRecipe(queryClient: QueryClient, id: number) {
  queryClient.setQueriesData<WeeklyTopData>({ queryKey: sharedRecipeKeys.weeklyTops() }, (prev) =>
    prev ? { ...prev, items: prev.items.filter((item) => item.id !== id) } : prev,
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
export async function cacheSharedRecipeDenial(
  queryClient: QueryClient,
  id: number,
  error: unknown,
) {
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
 * 훅(app/_hooks/recipes.ts)이 요청마다 부른다. 원본을 저장하지 않은 줄(favorite=null)도 즐겨찾기를 켜면 저장되므로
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
