import { useEffect, useRef, useState } from "react";

import { useInfiniteQuery, useQueryClient } from "@tanstack/react-query";
import { parseAsString, parseAsStringLiteral, useQueryState } from "nuqs";

import { STALE_TIME } from "@/api/cache-policy";
import { isApiError } from "@/api/errors";
import { flattenPages } from "@/api/paging";
import {
  SERVER_WEEK_RECHECK_MS,
  sharedPhotoUrl,
  type SharedRankingData,
  type SharedRankingSort,
  sharedRecipeKeys,
} from "@/api/shared-recipes";
import { useSharedRankingWeek } from "@/hooks/shared-recipes";
import { useDebounce } from "@/hooks/useDebounce";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { scheduleServerWeekRecheck, weekStartDate } from "@/lib/kst-week";

import { RANKING_SORT_VALUES, type RankingPage, type RankingSort } from "../../_lib/shared-recipes";
import { fetchRankingPage, type RankingPageParam } from "./api";

/**
 * 랭킹 화면을 열어 둔 동안 다시 받는 간격(#730, 사용자 결정 2026-12-09).
 * 순위 변동 기준이 매시간 정각이라 그대로 두면 처음 연 시각의 순위가 계속 보인다.
 */
const RANKING_REFETCH_INTERVAL = 10 * 60 * 1000;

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
 * 인기순은 서버가 첫 조회의 순서·순위 변동(같은 주 최근 KST 정각 대비, #729)을 고정한다. 최신순은 공유 시각·ID 뒤에서 이어 받는다.
 * 주가 바뀌면 키가 바뀌어 이전 주 페이지·nextCursor를 버리고 첫 페이지부터 새로 받는다(#730).
 */
function useSharedRankingQuery(sort: SharedRankingSort, q: string) {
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
    queryFn: ({ pageParam, signal }) => fetchRankingPage({ sort, q, pageParam }, signal),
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

/** 입력한 검색어를 잠깐 기다렸다 쓴다. 지우면 바로 빈 검색어 */
function useRankingKeyword(query: string) {
  const typedKeyword = query.trim();
  const debouncedKeyword = useDebounce(typedKeyword);
  return typedKeyword === "" ? "" : debouncedKeyword;
}

/** 실제 라우트: 정렬·검색어는 주소(?sort·?q), 랭킹(API 50)과 E52 ranking_viewed(full)·E03 기록 */
export function useLiveRankingContainer() {
  const [sort, setSort] = useQueryState(
    "sort",
    parseAsStringLiteral(RANKING_SORT_VALUES).withDefault("popular"),
  );
  const [query, setQuery] = useQueryState("q", parseAsString.withDefault(""));
  const keyword = useRankingKeyword(query);
  const rankingQuery = useSharedRankingQuery(sort, keyword);
  const trackedKey = useRef<string | null>(null);
  const trackedError = useRef<unknown>(null);

  useEffect(() => {
    if (!rankingQuery.data) return;
    const key = JSON.stringify([sort, keyword]);
    if (trackedKey.current === key) return;
    trackedKey.current = key;
    track("ranking_viewed", {
      ranking_view: "full",
      ranking_sort: sort,
      query_used: keyword !== "",
    });
  }, [rankingQuery.data, sort, keyword]);

  useEffect(() => {
    if (!rankingQuery.error || trackedError.current === rankingQuery.error) return;
    trackedError.current = rankingQuery.error;
    trackErrorShown(rankingQuery.error);
  }, [rankingQuery.error]);

  return {
    rankingQuery,
    sort,
    query,
    keyword,
    setQuery: (value: string) => void setQuery(value),
    setSort: (value: RankingSort) => void setSort(value),
    errorMessage:
      rankingQuery.isError && !rankingQuery.isFetchNextPageError
        ? getErrorMessage(rankingQuery.error)
        : undefined,
    retry: () => void rankingQuery.refetch(),
    restart: () => void rankingQuery.restart(),
  };
}

export type PreviewRankingOptions = {
  /** 랭킹(API 50). 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  ranking?: RankingPage;
  /** 처음 정렬. 미리보기용(피그마 p4.1.4-최신순), 기본 인기순 */
  initialSort?: RankingSort;
  /** 처음 검색어. 미리보기용(피그마 인풋 포커스·검색 결과 없음) */
  initialQuery?: string;
};

/** 미리보기: 정렬·검색어는 화면 안에서만 들고, 검색은 넘겨받은 줄을 제목으로 거른다 */
export function usePreviewRankingContainer({
  ranking,
  initialSort = "popular",
  initialQuery = "",
}: PreviewRankingOptions) {
  const [sort, setSort] = useState<RankingSort>(initialSort);
  const [query, setQuery] = useState(initialQuery);
  const keyword = useRankingKeyword(query);
  const preview = ranking && {
    ...ranking,
    content: keyword
      ? ranking.content.filter((item) => item.title.toLowerCase().includes(keyword.toLowerCase()))
      : ranking.content,
  };
  return { ranking: preview, sort, query, keyword, setQuery, setSort };
}
