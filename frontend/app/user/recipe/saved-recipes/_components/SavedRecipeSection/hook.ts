import { useEffect, useRef, useState } from "react";

import type {
  FavoriteTarget,
  MySharedRecipeList,
  SavedListFilter,
  SavedListSort,
  SavedRecipeList,
  SavedRecipeRow,
} from "../../_lib/saved-recipes";

export type ListSheet = "filter" | "sort";

export type SavedRecipeSectionOptions = {
  /** 저장한 레시피(API 33). 없으면 불러오는 중 */
  list?: SavedRecipeList;
  /** 내가 공유한 글(GET /user/shared-recipes/mine). "공유한 글" 필터에서만 쓴다. 없으면 불러오는 중 */
  sharedList?: MySharedRecipeList;
  /** live 모드에서 제어하는 필터(URL ?filter=). 없으면 미리보기용 로컬 상태를 쓴다 */
  filter?: SavedListFilter;
  /** live 모드에서 제어하는 정렬(URL ?sort=) */
  sort?: SavedListSort;
  onFilterChange?: (filter: SavedListFilter) => void;
  onSortChange?: (sort: SavedListSort) => void;
  /** live 모드 즐겨찾기 토글(API 36·37). 공유한 글 줄은 원본 레시피를 넘긴다 */
  onToggleFavorite?: (target: FavoriteTarget) => void;
  /** 추가 페이지 로드(무한 스크롤) */
  hasNextPage?: boolean;
  isFetchingNextPage?: boolean;
  onLoadMore?: () => void;
  /** 처음 필터·정렬. 미리보기용 */
  initialFilter?: SavedListFilter;
  initialSort?: SavedListSort;
  /** 처음부터 필터 또는 정렬 시트를 열어 둔다. 미리보기용(p4.1-레시피-레시피 필터·정렬) */
  initialSheet?: ListSheet;
};

/**
 * 레시피 탭 아래 목록의 필터·정렬·시트·즐겨찾기 상태와 무한 스크롤.
 * live 모드(onFilterChange가 있음)는 URL이 필터·정렬을, 서버가 즐겨찾기를 갖고, 미리보기는 로컬 상태로 흉내 낸다
 */
export function useSavedRecipeSection({
  list,
  sharedList,
  filter,
  sort,
  onFilterChange,
  onSortChange,
  onToggleFavorite,
  hasNextPage = false,
  isFetchingNextPage = false,
  onLoadMore,
  initialFilter = "ALL",
  initialSort = "SAVED_DESC",
  initialSheet,
}: SavedRecipeSectionOptions) {
  const [localFilter, setLocalFilter] = useState<SavedListFilter>(initialFilter);
  const [localSort, setLocalSort] = useState<SavedListSort>(initialSort);
  const [openSheet, setOpenSheet] = useState<ListSheet | null>(initialSheet ?? null);
  const [favoriteOverrides, setFavoriteOverrides] = useState<ReadonlyMap<number, boolean>>(
    () => new Map(),
  );
  const sentinelRef = useRef<HTMLDivElement | null>(null);
  const onLoadMoreRef = useRef(onLoadMore);
  const hasLoadMore = onLoadMore !== undefined;

  useEffect(() => {
    onLoadMoreRef.current = onLoadMore;
  }, [onLoadMore]);

  const isLiveControlled = onFilterChange !== undefined;
  const activeFilter = filter ?? localFilter;
  const activeSort = sort ?? localSort;
  const isShared = activeFilter === "SHARED";

  const isFavorite = (target: FavoriteTarget) =>
    isLiveControlled
      ? target.favorite
      : (favoriteOverrides.get(target.recipeId) ?? target.favorite);

  // live 모드에서는 서버가 필터·정렬대로 내려준 목록(공유한 글은 SHARED_DESC·SHARED_ASC, #681)을 그대로 쓴다. 미리보기는 샘플을 여기서 거르고 뒤집는다
  const savedRows = isLiveControlled
    ? (list?.content ?? [])
    : previewRows(list?.content ?? [], activeFilter, activeSort, isFavorite);
  const sharedRows =
    isLiveControlled || activeSort !== "SAVED_ASC"
      ? (sharedList?.content ?? [])
      : [...(sharedList?.content ?? [])].reverse();
  const isLoaded = isShared ? sharedList !== undefined : list !== undefined;
  const rowCount = isShared ? sharedRows.length : savedRows.length;
  const hasChips = activeSort !== "SAVED_DESC" || activeFilter !== "ALL";

  const handleFilterChange = (next: SavedListFilter) => {
    if (onFilterChange) onFilterChange(next);
    else setLocalFilter(next);
  };

  const handleSortChange = (next: SavedListSort) => {
    if (onSortChange) onSortChange(next);
    else setLocalSort(next);
  };

  const handleToggleFavorite = (target: FavoriteTarget) => {
    if (onToggleFavorite) {
      onToggleFavorite(target);
      return;
    }
    setFavoriteOverrides((prev) => new Map(prev).set(target.recipeId, !isFavorite(target)));
  };

  useEffect(() => {
    if (!hasNextPage || isFetchingNextPage || !hasLoadMore) return;
    const target = sentinelRef.current;
    if (!target || typeof IntersectionObserver === "undefined") return;
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries.some((entry) => entry.isIntersecting)) onLoadMoreRef.current?.();
      },
      { rootMargin: "120px" },
    );
    observer.observe(target);
    return () => observer.disconnect();
  }, [hasNextPage, isFetchingNextPage, hasLoadMore]);

  return {
    activeFilter,
    activeSort,
    isShared,
    isFavorite,
    savedRows,
    sharedRows,
    isLoaded,
    rowCount,
    hasChips,
    openSheet,
    setOpenSheet,
    handleFilterChange,
    handleSortChange,
    handleToggleFavorite,
    sentinelRef,
  };
}

/** 미리보기 샘플을 필터·정렬대로 거르고 뒤집는다(샘플은 최신 저장순) */
function previewRows(
  rows: SavedRecipeRow[],
  filter: SavedListFilter,
  sort: SavedListSort,
  isFavorite: (target: FavoriteTarget) => boolean,
): SavedRecipeRow[] {
  const filtered =
    filter === "FAVORITE"
      ? rows.filter(isFavorite)
      : filter === "UNSAVED"
        ? rows.filter((row) => !row.saved)
        : rows;
  return sort === "SAVED_ASC" ? [...filtered].reverse() : filtered;
}
