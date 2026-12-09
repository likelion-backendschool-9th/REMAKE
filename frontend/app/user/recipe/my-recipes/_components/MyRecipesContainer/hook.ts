import { useEffect, useMemo, useRef, useState } from "react";

import { parseAsStringLiteral, useQueryState } from "nuqs";

import { useSavedRecipesInfiniteQuery } from "@/hooks/recipes";
import { useMySharedRecipesQuery } from "@/hooks/shared-recipes";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";

import { useFavoriteToggle } from "../../../_hooks/useFavoriteToggle";
import {
  type FavoriteTarget,
  SAVED_LIST_SORT_VALUES,
  type SavedListSort,
  type SavedRecipeList,
  type SavedRecipeRow,
  toSavedListSortEventValue,
  toSavedRecipeList,
} from "../../../_lib/saved-recipe-list";
import {
  MY_RECIPE_TAB_VALUES,
  type MyRecipeTab,
  type MySharedRecipeCard,
  type MySharedRecipeCardList,
} from "../../_lib/my-recipes";

/** 미리보기: 샘플을 탭·정렬대로 거르고 뒤집는다(샘플은 최신 저장순). 별은 화면 안에서만 바뀐다 */
export function usePreviewMyRecipes({
  recipes,
  sharedCards,
  initialTab,
}: {
  recipes?: SavedRecipeList;
  sharedCards?: MySharedRecipeCardList;
  initialTab: MyRecipeTab;
}) {
  const [tab, setTab] = useState<MyRecipeTab>(initialTab);
  const [sort, setSort] = useState<SavedListSort>("SAVED_DESC");
  const [favorites, setFavorites] = useState<ReadonlyMap<number, boolean>>(() => new Map());

  const withFavorite = (row: SavedRecipeRow): SavedRecipeRow => ({
    ...row,
    favorite: favorites.get(row.recipeId) ?? row.favorite,
  });
  const ordered = <T>(items: readonly T[]) =>
    sort === "SAVED_ASC" ? [...items].reverse() : [...items];

  const allRows = recipes ? ordered(recipes.content.map(withFavorite)) : undefined;
  const rows = tab === "favorite" ? allRows?.filter((row) => row.favorite) : allRows;
  const cards = sharedCards ? ordered(sharedCards.content) : undefined;
  const count = tab === "shared" ? sharedCards?.totalCount : rows?.length;

  return {
    tab,
    setTab,
    sort,
    setSort,
    count,
    rows,
    cards,
    toggleFavorite: (target: FavoriteTarget) =>
      setFavorites((prev) => new Map(prev).set(target.recipeId, !target.favorite)),
  };
}

/**
 * 실제 라우트: 탭은 ?tab=, 정렬은 ?sort=(nuqs, 기본값이면 주소에서 뺀다). 레시피 상세에서 뒤로 오면 보던 탭·정렬로 돌아온다.
 * 전체·즐겨찾기 탭은 API 33(ALL·FAVORITE), 공유 탭은 내 공유 글 목록(SHARED_DESC·SHARED_ASC). 별은 API 36·37(E77).
 * E46 recipe_saved_list_viewed는 전체·즐겨찾기 목록이 도착할 때 보기마다 한 번 보낸다(레시피 홈 저장 목록과 같은 규칙).
 */
export function useLiveMyRecipes() {
  const [tab, setTab] = useQueryState(
    "tab",
    parseAsStringLiteral(MY_RECIPE_TAB_VALUES).withDefault("all"),
  );
  const [sort, setSort] = useQueryState(
    "sort",
    parseAsStringLiteral(SAVED_LIST_SORT_VALUES).withDefault("SAVED_DESC"),
  );
  const toast = useTimedToast<string>();
  const { pendingFavoriteIds, toggleFavorite } = useFavoriteToggle(toast.show);
  const isShared = tab === "shared";
  const filter = tab === "favorite" ? "FAVORITE" : "ALL";

  const savedQuery = useSavedRecipesInfiniteQuery({ filter, sort }, { enabled: !isShared });
  const sharedQuery = useMySharedRecipesQuery({
    sort: sort === "SAVED_ASC" ? "SHARED_ASC" : "SHARED_DESC",
    enabled: isShared,
  });
  const activeQuery = isShared ? sharedQuery : savedQuery;

  const savedPages = savedQuery.data?.pages;
  const list = useMemo(
    () => (savedPages ? toSavedRecipeList(savedPages) : undefined),
    [savedPages],
  );
  // 전체 탭은 totalCount(전체 보기 개수), 즐겨찾기 탭은 거른 결과 수(totalElements)
  const savedCount =
    filter === "ALL" ? savedPages?.[0]?.totalCount : savedPages?.[0]?.totalElements;
  const cards = useMemo<MySharedRecipeCard[] | undefined>(
    () =>
      sharedQuery.data?.content.map((item) => ({
        id: item.id,
        status: item.status,
        title: item.title ?? null,
        imageUrl: item.imageUrl ?? null,
      })),
    [sharedQuery.data],
  );

  // E46: 전체·즐겨찾기 목록을 처음 받거나 보기(탭·정렬)가 바뀌어 받았을 때 한 번
  const lastTrackedListKeyRef = useRef<string | null>(null);
  useEffect(() => {
    if (isShared || !savedQuery.isSuccess || !list) return;
    const key = `${filter}:${sort}`;
    if (lastTrackedListKeyRef.current === key) return;
    lastTrackedListKeyRef.current = key;
    track("recipe_saved_list_viewed", {
      saved_count: list.totalCount,
      list_filter: filter === "FAVORITE" ? "favorite" : "all",
      list_sort: toSavedListSortEventValue(sort),
    });
  }, [isShared, savedQuery.isSuccess, list, filter, sort]);

  // E03 error_shown: 목록 오류 화면을 보였을 때 한 번
  const lastTrackedErrorRef = useRef<unknown>(null);
  const hasActiveData = activeQuery.data !== undefined;
  useEffect(() => {
    if (!activeQuery.isError || hasActiveData) return;
    if (lastTrackedErrorRef.current === activeQuery.error) return;
    lastTrackedErrorRef.current = activeQuery.error;
    trackErrorShown(activeQuery.error);
  }, [activeQuery.isError, activeQuery.error, hasActiveData]);

  return {
    tab,
    setTab: (next: MyRecipeTab) => void setTab(next === "all" ? null : next),
    sort,
    setSort: (next: SavedListSort) => void setSort(next === "SAVED_DESC" ? null : next),
    count: isShared ? sharedQuery.data?.totalCount : savedCount,
    rows: isShared ? undefined : list?.content,
    cards: isShared ? cards : undefined,
    toggleFavorite,
    pendingFavoriteIds,
    errorMessage: activeQuery.isError && !hasActiveData ? getErrorMessage(activeQuery.error) : null,
    retry: () => void activeQuery.refetch(),
    isRetrying: activeQuery.isFetching,
    /** 목록 끝 무한 스크롤(LoadMore)에 넘길 지금 탭의 쿼리. 아직 받은 값이 없으면 null */
    loadMoreQuery: hasActiveData ? activeQuery : null,
    toast,
  };
}
