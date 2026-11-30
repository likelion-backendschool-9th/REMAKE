"use client";

import { useEffect, useRef, useState } from "react";
import Link from "next/link";

import { StarIcon } from "@solar-icons/react/bold";

import { Chip } from "@/components/Chip/Chip";
import { Dropdown } from "@/components/Dropdown/Dropdown";
import { EmptyState } from "@/components/EmptyState/EmptyState";
import { IconButton } from "@/components/IconButton/IconButton";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { TextButton } from "@/components/TextButton/TextButton";

import { formatIngredientSummary, recipePath } from "../../../_lib/recipe";
import {
  SAVED_RECIPE_FILTERS,
  SAVED_RECIPE_SORT_LABEL,
  type SavedRecipeFilter,
  type SavedRecipeList,
  type SavedRecipeRow,
  type SavedRecipeSort,
} from "../../_lib/saved-recipes";

import styles from "./SavedRecipeSection.module.css";

type SavedRecipeSectionProps = {
  /** 저장한 레시피(API 33). 없으면 불러오는 중 */
  list?: SavedRecipeList;
  /** live 모드에서 제어하는 필터·정렬. 없으면 미리보기용 로컬 상태를 쓴다 */
  filter?: SavedRecipeFilter;
  sort?: SavedRecipeSort;
  onFilterChange?: (filter: SavedRecipeFilter) => void;
  /** 정렬 시트(#323)에서 고른 정렬을 전달받을 콜백(API 33 sort 파라미터에 연결됨) */
  onSortChange?: (sort: SavedRecipeSort) => void;
  /** live 모드 즐겨찾기 토글(API 36·37) */
  onToggleFavorite?: (row: SavedRecipeRow) => void;
  /** 즐겨찾기 요청 중인 레시피 id 집합(행별 중복 클릭 방지) */
  pendingFavoriteIds?: ReadonlySet<number>;
  /** 목록 조회 실패 문구 */
  errorMessage?: string | null;
  onRetry?: () => void;
  /** 추가 페이지 로드(무한 스크롤) */
  hasNextPage?: boolean;
  isFetchingNextPage?: boolean;
  onLoadMore?: () => void;
};

/**
 * 저장한 레시피(API 33): "저장한 레시피 N", 칩(전체·즐겨찾기·바로 가능), 정렬, 줄(제목·재료 요약 +N·별).
 * 줄을 누르면 레시피 상세(p4.1.1), 별은 즐겨찾기 켜고 끄기(API 36·37). list가 없으면 불러오는 중.
 */
export function SavedRecipeSection({
  list,
  filter,
  sort,
  onFilterChange,
  onToggleFavorite,
  pendingFavoriteIds,
  errorMessage = null,
  onRetry,
  hasNextPage = false,
  isFetchingNextPage = false,
  onLoadMore,
}: SavedRecipeSectionProps) {
  const [localFilter, setLocalFilter] = useState<SavedRecipeFilter>("ALL");
  const [localSort] = useState<SavedRecipeSort>("SAVED_DESC");
  const [favoriteOverrides, setFavoriteOverrides] = useState<ReadonlyMap<number, boolean>>(
    () => new Map(),
  );
  const sentinelRef = useRef<HTMLDivElement | null>(null);
  const onLoadMoreRef = useRef(onLoadMore);
  const hasLoadMore = onLoadMore !== undefined;

  useEffect(() => {
    onLoadMoreRef.current = onLoadMore;
  }, [onLoadMore]);

  const isLiveControlled = onFilterChange !== undefined || onToggleFavorite !== undefined;
  const activeFilter = filter ?? localFilter;
  const activeSort = sort ?? localSort;

  const isFavorite = (row: SavedRecipeRow) =>
    isLiveControlled ? row.favorite : (favoriteOverrides.get(row.recipeId) ?? row.favorite);

  // live 모드에서는 서버가 filter·sort대로 걸러 내려준 목록을 그대로 쓴다(바로 가능·즐겨찾기 포함)
  const rows = isLiveControlled
    ? (list?.content ?? [])
    : (list?.content.filter((row) => activeFilter !== "FAVORITE" || isFavorite(row)) ?? []);

  const handleFilterClick = (nextFilter: SavedRecipeFilter) => {
    if (onFilterChange) onFilterChange(nextFilter);
    else setLocalFilter(nextFilter);
  };

  const handleToggleFavorite = (row: SavedRecipeRow) => {
    if (onToggleFavorite) {
      onToggleFavorite(row);
      return;
    }
    setFavoriteOverrides((prev) => new Map(prev).set(row.recipeId, !isFavorite(row)));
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

  return (
    <section className={styles.section} aria-labelledby="saved-recipes-title">
      <h2 id="saved-recipes-title" className={styles.title}>
        저장한 레시피
        {list && <span className={styles.count}>{list.totalCount}</span>}
      </h2>

      <div className={styles.controls}>
        <div className={styles.filters}>
          {SAVED_RECIPE_FILTERS.map((option) => (
            <Chip
              key={option.value}
              variant="soft"
              isSelected={activeFilter === option.value}
              onClick={() => handleFilterClick(option.value)}
              className={styles.chip}
            >
              {option.label}
            </Chip>
          ))}
        </div>
        {/* TODO(#323): 정렬 시트(최신·오래된 저장순) 화면 보완 시 SelectSheet를 열고 onSortChange를 연결한다 */}
        <Dropdown>{SAVED_RECIPE_SORT_LABEL[activeSort]}</Dropdown>
      </div>

      {errorMessage && !list ? (
        <div className={styles.errorBox}>
          <EmptyState className={styles.errorEmpty}>{errorMessage}</EmptyState>
          {onRetry && <TextButton onClick={onRetry}>다시 시도</TextButton>}
        </div>
      ) : !list ? (
        <div className={styles.skeletons} aria-busy="true">
          <Skeleton width="100%" height="2.75rem" />
          <Skeleton width="100%" height="2.75rem" />
        </div>
      ) : rows.length === 0 ? (
        // 피그마 p4.1-레시피-빈 리스트. totalCount(전체 저장 수)로 전체 비어 있음과 필터 결과 없음을 구분한다
        <EmptyState className={styles.empty}>
          {list.totalCount === 0 ? "레시피를 추가해 주세요" : "조건에 맞는 레시피가 없어요"}
        </EmptyState>
      ) : (
        <>
          <ul className={styles.rows}>
            {rows.map((row) => (
              <li key={row.recipeId} className={styles.row}>
                <Link href={recipePath(row.recipeId)} className={styles.rowLink}>
                  <span className={styles.name}>{row.title}</span>
                  <span className={styles.ingredients}>
                    {formatIngredientSummary(row.ingredientSummary, row.extraIngredientCount)}
                  </span>
                </Link>
                <IconButton
                  icon={<StarIcon />}
                  label={`${row.title} 즐겨찾기`}
                  aria-pressed={isFavorite(row)}
                  disabled={pendingFavoriteIds?.has(row.recipeId)}
                  onClick={() => handleToggleFavorite(row)}
                  className={styles.star}
                />
              </li>
            ))}
          </ul>
          {isFetchingNextPage && (
            <div className={styles.loadMoreSkeleton} aria-busy="true">
              <Skeleton width="100%" height="2.75rem" />
            </div>
          )}
          {hasNextPage && <div ref={sentinelRef} className={styles.sentinel} aria-hidden="true" />}
        </>
      )}
    </section>
  );
}
