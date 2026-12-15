import { type MouseEvent, useEffect, useMemo, useRef, useState } from "react";

import { parseAsStringLiteral, useQueryState } from "nuqs";

import type { MySharedRecipeSort } from "@/api/shared-recipes";
import { SNACKBAR_VISIBLE_MS } from "@/components/Snackbar/Snackbar";
import { useSavedRecipesInfiniteQuery } from "@/hooks/recipes";
import { useMySharedRecipesQuery } from "@/hooks/shared-recipes";
import { useUsageQuotasQuery } from "@/hooks/usage-quotas";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";

import { useQuickRecipeGeneration } from "../../../../_hooks/useQuickRecipeGeneration";
import { useFavoriteToggle } from "../../../_hooks/useFavoriteToggle";
import {
  SAVED_LIST_FILTER_VALUES,
  SAVED_LIST_SORT_VALUES,
  type SavedListFilter,
  type SavedListSort,
  type SavedRecipeList,
  toSavedListFilterEventValue,
  toSavedListSortEventValue,
  toSavedRecipeList,
} from "../../_lib/saved-recipes";

export type RecipesContainerOptions = {
  /** 빠른 레시피 생성 모달을 처음부터 연다. 미리보기용 */
  initialQuickModalOpen?: boolean;
  /** 오늘 남은 레시피 생성 횟수. 미리보기용, 실제 화면은 API 27에서 받는다 */
  remainingRecipes?: number;
  /** 프리미엄 구독 중인지. 미리보기용, 실제 화면은 API 5 plan */
  isPremium?: boolean;
  /** 처음부터 횟수 소진 스낵바를 띄운다. 미리보기용(p4.1-레시피-생성 횟수 소진) */
  initialQuotaSnackbar?: boolean;
  /** true면 빠른 생성(API 28)과 프로필(API 5)을 실제로 부른다. 미리보기(app/dev)는 false라 요청을 보내지 않는다 */
  live?: boolean;
};

/** p4.1 레시피 홈: 빠른 생성(확인 모달·생성 중·실패)과 남은 횟수(API 27), 횟수 소진 스낵바 */
export function useRecipesContainer({
  initialQuickModalOpen = false,
  remainingRecipes,
  isPremium: isPremiumPreview = false,
  initialQuotaSnackbar = false,
  live = false,
}: RecipesContainerOptions) {
  const [isQuickModalOpen, setIsQuickModalOpen] = useState(initialQuickModalOpen);
  const toast = useTimedToast<string>();
  const quotaSnackbar = useTimedToast<true>(initialQuotaSnackbar || null, SNACKBAR_VISIBLE_MS);
  // 빠른 생성(API 28)·생성 중·실패 화면. 빠른 사용 버튼의 "레시피"와 같은 훅을 쓴다
  const generation = useQuickRecipeGeneration({
    enabled: live,
    onError: (error) => toast.show(getErrorMessage(error)),
  });

  // 오늘 남은 생성 횟수(API 27). 받기 전에는 소진으로 보지 않는다(서버가 429로 막으면 소진 화면)
  const quota = useUsageQuotasQuery({ enabled: live });
  const remaining = live ? quota.data?.recipe.remaining : remainingRecipes;
  const isQuotaExhausted = remaining === 0;
  const isPremium = live ? generation.isPremium : isPremiumPreview;

  /** 횟수를 다 썼으면 생성 카드 대신 스낵바(5초). 토스트와 같이 뜨지 않게 토스트는 내린다 */
  const showQuotaSnackbar = () => {
    toast.dismiss();
    quotaSnackbar.show(true);
  };

  return {
    generation,
    isPremium,
    isQuotaExhausted,
    /** 빠른 생성 카드: 횟수를 다 썼으면 스낵바, 아니면 확인 모달 */
    handleQuickClick: () => (isQuotaExhausted ? showQuotaSnackbar() : setIsQuickModalOpen(true)),
    /** 커스텀 생성 카드(링크): 횟수를 다 썼으면 이동하지 않고 스낵바 */
    handleCustomClick: (event: MouseEvent) => {
      if (!isQuotaExhausted) return;
      event.preventDefault();
      showQuotaSnackbar();
    },
    isQuickModalOpen,
    closeQuickModal: () => setIsQuickModalOpen(false),
    confirmQuickModal: () => {
      setIsQuickModalOpen(false);
      generation.start();
    },
    toast,
    quotaSnackbar,
  };
}

/**
 * 실제 라우트용 저장 목록(API 33·36·37, 공유한 글은 내 공유 글 목록, URL 상태 ?filter=·?sort= nuqs, E46·E77).
 * 전체 보기와 저장하지 않은 글(filter=UNSAVED)은 생성 뒤 3일 이내 미저장 레시피를 함께 보여 주고(#681),
 * 공유한 글은 정렬 값을 SHARED_DESC·SHARED_ASC로 매핑해 요청한다.
 */
export function useLiveSavedRecipeSection(onErrorToast: (message: string) => void) {
  const [listFilter, setListFilter] = useQueryState(
    "filter",
    parseAsStringLiteral(SAVED_LIST_FILTER_VALUES).withDefault("ALL"),
  );
  const [listSort, setListSort] = useQueryState(
    "sort",
    parseAsStringLiteral(SAVED_LIST_SORT_VALUES).withDefault("SAVED_DESC"),
  );
  const isShared = listFilter === "SHARED";
  const isUnsaved = listFilter === "UNSAVED";
  const filter =
    listFilter === "FAVORITE" ? "FAVORITE" : listFilter === "UNSAVED" ? "UNSAVED" : "ALL";
  const sort = listSort;
  const sharedSort: MySharedRecipeSort = listSort === "SAVED_ASC" ? "SHARED_ASC" : "SHARED_DESC";
  // 저장 목록 줄과 공유한 글 줄(원본 레시피) 모두 같은 즐겨찾기 API를 쓴다
  const { pendingFavoriteIds, toggleFavorite } = useFavoriteToggle(onErrorToast);
  const lastTrackedListKeyRef = useRef<string | null>(null);
  const lastTrackedErrorRef = useRef<unknown>(null);

  // 제목 옆 "사용자 레시피 N"은 저장 목록(API 33)의 totalCount(필터와 상관없는 전체 개수)라 공유한 글 보기에서도 저장 목록을 받는다.
  // 공유한 글은 저장 목록의 정렬과 상관없으므로 기본 보기(전체·최신 저장순, 대개 이미 받은 캐시)로 받아,
  // ?filter=SHARED로 바로 들어오거나 공유한 글에서 정렬을 바꿔도 숫자가 사라지지 않게 한다
  const savedQuery = useSavedRecipesInfiniteQuery(
    isShared ? { filter: "ALL", sort: "SAVED_DESC" } : { filter, sort },
  );
  const sharedQuery = useMySharedRecipesQuery({ sort: sharedSort, enabled: isShared });
  const activeQuery = isShared ? sharedQuery : savedQuery;

  const list = useMemo<SavedRecipeList | undefined>(
    () => (savedQuery.data ? toSavedRecipeList(savedQuery.data.pages) : undefined),
    [savedQuery.data],
  );

  // E46 recipe_saved_list_viewed: 처음 목록을 보거나 보기가 바뀌어 서버 결과가 도착했을 때 1회 기록.
  // 공유한 글·저장하지 않은 글 보기는 events.md list_filter(all|favorite|available) 범위 밖이라 보내지 않는다(#681)
  useEffect(() => {
    if (isShared || isUnsaved || !savedQuery.isSuccess || !list) return;
    const trackedFilter = filter === "FAVORITE" ? "FAVORITE" : "ALL";
    const key = `${trackedFilter}:${sort}`;
    if (lastTrackedListKeyRef.current === key) return;
    lastTrackedListKeyRef.current = key;
    track("recipe_saved_list_viewed", {
      saved_count: list.totalCount,
      list_filter: toSavedListFilterEventValue(trackedFilter),
      list_sort: toSavedListSortEventValue(sort),
    });
  }, [isShared, isUnsaved, savedQuery.isSuccess, list, filter, sort]);

  // E03 error_shown: 목록 조회 오류 화면을 보였을 때 1회 기록
  const hasActiveData = activeQuery.data !== undefined;
  useEffect(() => {
    if (!activeQuery.isError || hasActiveData) return;
    if (lastTrackedErrorRef.current === activeQuery.error) return;
    lastTrackedErrorRef.current = activeQuery.error;
    trackErrorShown(activeQuery.error);
  }, [activeQuery.isError, activeQuery.error, hasActiveData]);

  const handleLoadMore = () => {
    if (!activeQuery.hasNextPage || activeQuery.isFetchingNextPage) return;
    void activeQuery.fetchNextPage().then((result) => {
      if (result.isError) {
        trackErrorShown(result.error);
        onErrorToast(getErrorMessage(result.error));
      }
    });
  };

  return {
    list,
    sharedList: sharedQuery.data,
    filter: listFilter,
    sort: listSort,
    setFilter: (next: SavedListFilter) => void setListFilter(next === "ALL" ? null : next),
    setSort: (next: SavedListSort) => void setListSort(next === "SAVED_DESC" ? null : next),
    toggleFavorite,
    pendingFavoriteIds,
    errorMessage: activeQuery.isError ? getErrorMessage(activeQuery.error) : null,
    retry: () => void activeQuery.refetch(),
    hasNextPage: Boolean(activeQuery.hasNextPage),
    isFetchingNextPage: activeQuery.isFetchingNextPage,
    handleLoadMore,
  };
}
