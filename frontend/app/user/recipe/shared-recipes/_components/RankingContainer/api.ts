import { api, unwrap } from "@/api/client";
import type { SharedRankingData, SharedRankingSort } from "@/api/shared-recipes";

/** 랭킹은 정렬에 관계없이 10개씩 더 불러온다. */
const RANKING_PAGE_SIZE = 10;

/** cursor를 생략한 기존 BE와의 배포 호환을 위해서만 page를 사용한다. */
export type RankingPageParam = { cursor: string; page?: never } | { page: number; cursor?: never };

/** 랭킹 한 페이지(API 50 GET /user/shared-recipes/ranking) */
export async function fetchRankingPage(
  params: { sort: SharedRankingSort; q: string; pageParam: RankingPageParam },
  signal?: AbortSignal,
): Promise<SharedRankingData> {
  return unwrap(
    await api.GET("/api/v1/user/shared-recipes/ranking", {
      params: {
        query: {
          sort: params.sort,
          q: params.q,
          ...params.pageParam,
          size: RANKING_PAGE_SIZE,
        },
      },
      signal,
    }),
  );
}
