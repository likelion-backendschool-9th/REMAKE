"use client";

import { type ReactNode, useEffect, useRef, useState } from "react";
import Link from "next/link";

import { StarIcon } from "@solar-icons/react/bold";

import { EmptyState } from "@/components/EmptyState/EmptyState";
import { IconButton } from "@/components/IconButton/IconButton";
import { ListErrorState } from "@/components/ListErrorState/ListErrorState";
import { SelectSheet } from "@/components/SelectSheet/SelectSheet";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { TextButton } from "@/components/TextButton/TextButton";
import { formatMonthDay } from "@/lib/format";

import { recipeResultPath } from "../../../../_lib/recipe-generation";
import { IngredientSummary } from "../../../_components/IngredientSummary/IngredientSummary";
import { recipePath, sharedRecipePath } from "../../../_lib/recipe";
import {
  type FavoriteTarget,
  type MySharedRecipeList,
  type MySharedRecipeRow,
  SAVED_LIST_FILTER_LABEL,
  SAVED_LIST_FILTER_VALUES,
  SAVED_LIST_SORT_LABEL,
  SAVED_LIST_SORT_VALUES,
  type SavedListFilter,
  type SavedListSort,
  type SavedRecipeList,
  type SavedRecipeRow,
} from "../../_lib/saved-recipes";

import styles from "./SavedRecipeSection.module.css";

const SORT_OPTIONS = SAVED_LIST_SORT_VALUES.map((value) => ({
  value,
  label: SAVED_LIST_SORT_LABEL[value],
}));

type ListSheet = "filter" | "sort";

type SavedRecipeSectionProps = {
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
  /** 필터 시트에 보일 항목. 기본은 4개 모두 */
  filterOptions?: readonly SavedListFilter[];
  /** live 모드 즐겨찾기 토글(API 36·37). 공유한 글 줄은 원본 레시피를 넘긴다 */
  onToggleFavorite?: (target: FavoriteTarget) => void;
  /** 즐겨찾기 요청 중인 레시피 id 집합(행별 중복 클릭 방지) */
  pendingFavoriteIds?: ReadonlySet<number>;
  /** 목록 조회 실패 문구 */
  errorMessage?: string | null;
  onRetry?: () => void;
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
 * 레시피 탭 아래 목록(피그마 p4.1 6535-7513): 제목 줄("저장한 레시피 N" + 오른쪽 "레시피 필터 | 레시피 정렬"), 줄(제목·재료 요약·별).
 * 필터 시트(6536-7679): 전체(기본)·즐겨찾기·공유한 글·저장하지 않은 글. 정렬 시트(6536-7819): 최신 저장순(기본)·오래된 순.
 * 기본값(전체·최신 저장순)이 아닌 값을 고르면 제목 줄 아래에 칩 줄이 생긴다(6536-8414). 칩 줄에는 정렬 칩이 늘 먼저 있고,
 * 필터가 전체가 아니면 필터 칩이 뒤에 붙는다. 칩을 누르면 그 시트가 다시 열린다(12/7 2차 테스트 반영).
 * 저장 목록 줄을 누르면 레시피 상세(p4.1.1), 별은 즐겨찾기 켜고 끄기(API 36·37).
 * 저장하지 않은 레시피(만든 뒤 3일 동안 남음, #681)는 이름 옆 주황 점이고, 누르면 저장 북마크가 있는 생성 결과(p4.1.3)로 간다.
 * 공유한 글은 같은 자리에 내 공유 글을 보이고(제목·공유 날짜), 누르면 공유 상세(p4.1.4.2)로 간다.
 * 공유한 글 줄의 별은 원본 레시피의 즐겨찾기다. 원본을 저장 목록에 두지 않은 글은 회색 별이고, 누르면 저장과 함께 즐겨찾기된다(#671).
 */
export function SavedRecipeSection({
  list,
  sharedList,
  filter,
  sort,
  onFilterChange,
  onSortChange,
  filterOptions = SAVED_LIST_FILTER_VALUES,
  onToggleFavorite,
  pendingFavoriteIds,
  errorMessage = null,
  onRetry,
  hasNextPage = false,
  isFetchingNextPage = false,
  onLoadMore,
  initialFilter = "ALL",
  initialSort = "SAVED_DESC",
  initialSheet,
}: SavedRecipeSectionProps) {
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

  // live 모드에서는 서버가 필터·정렬대로 내려준 목록을 그대로 쓴다. 미리보기는 샘플을 여기서 거르고 뒤집는다.
  // live 공유한 글은 내 공유 글 목록에 정렬 값이 생기기 전(#681)까지 최신 공유순 그대로다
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

  const renderStar = (target: FavoriteTarget, title: string) => (
    <FavoriteStar
      title={title}
      isFavorite={isFavorite(target)}
      disabled={pendingFavoriteIds?.has(target.recipeId)}
      onToggle={() => handleToggleFavorite(target)}
    />
  );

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
    <>
      <section
        className={styles.section}
        aria-labelledby="saved-recipes-title"
        data-chips={hasChips || undefined}
      >
        <div className={styles.header}>
          <div className={styles.heading}>
            <h2 id="saved-recipes-title" className={styles.title}>
              저장한 레시피
              {list !== undefined && <span className={styles.count}>{list.totalCount}</span>}
            </h2>
            <div className={styles.controls}>
              <TextButton
                tone="neutral"
                aria-haspopup="dialog"
                aria-expanded={openSheet === "filter"}
                onClick={() => setOpenSheet("filter")}
              >
                레시피 필터
              </TextButton>
              <span className={styles.divider} aria-hidden="true" />
              <TextButton
                tone="neutral"
                aria-haspopup="dialog"
                aria-expanded={openSheet === "sort"}
                onClick={() => setOpenSheet("sort")}
              >
                레시피 정렬
              </TextButton>
            </div>
          </div>

          {hasChips && (
            // 피그마 6536-8414: 고른 정렬·필터 칩(정렬 먼저). 누르면 그 시트를 연다
            <div className={styles.chips}>
              <ConditionChip
                label={SAVED_LIST_SORT_LABEL[activeSort]}
                sheetName="레시피 정렬"
                isOpen={openSheet === "sort"}
                onOpen={() => setOpenSheet("sort")}
              />
              {activeFilter !== "ALL" && (
                <ConditionChip
                  label={SAVED_LIST_FILTER_LABEL[activeFilter]}
                  sheetName="레시피 필터"
                  isOpen={openSheet === "filter"}
                  onOpen={() => setOpenSheet("filter")}
                />
              )}
            </div>
          )}
        </div>

        {errorMessage && !isLoaded ? (
          <ListErrorState className={styles.empty} message={errorMessage} onRetry={onRetry} />
        ) : !isLoaded ? (
          <div className={styles.skeletons} aria-busy="true">
            <Skeleton width="100%" height="2.75rem" />
            <Skeleton width="100%" height="2.75rem" />
          </div>
        ) : rowCount === 0 ? (
          // 피그마 p4.1-레시피-빈 리스트. 전체 개수(totalCount)로 아예 비어 있음과 거른 결과 없음을 구분한다
          <EmptyState className={styles.empty}>
            {emptyMessage(activeFilter, list?.totalCount ?? 0)}
          </EmptyState>
        ) : (
          <>
            <ul className={styles.rows}>
              {isShared
                ? sharedRows.map((row) => (
                    <SharedRow
                      key={row.id}
                      row={row}
                      // 원본을 저장 목록에 두지 않았으면(favorite=null) 꺼진 별. 누르면 저장과 함께 즐겨찾기된다(#671)
                      star={renderStar(
                        { recipeId: row.recipeId, favorite: row.favorite ?? false },
                        row.title ?? "숨겨진 공유 글",
                      )}
                    />
                  ))
                : savedRows.map((row) => (
                    <SavedRow key={row.recipeId} row={row} star={renderStar(row, row.title)} />
                  ))}
            </ul>
            {isFetchingNextPage && (
              <div className={styles.loadMoreSkeleton} aria-busy="true">
                <Skeleton width="100%" height="2.75rem" />
              </div>
            )}
            {hasNextPage && (
              <div ref={sentinelRef} className={styles.sentinel} aria-hidden="true" />
            )}
          </>
        )}
      </section>
      <SelectSheet
        isOpen={openSheet === "filter"}
        onClose={() => setOpenSheet(null)}
        title="레시피 필터"
        options={filterOptions.map((value) => ({ value, label: SAVED_LIST_FILTER_LABEL[value] }))}
        defaultValues={[activeFilter]}
        onConfirm={([value]) => {
          if (value) handleFilterChange(value);
          setOpenSheet(null);
        }}
      />
      <SelectSheet
        isOpen={openSheet === "sort"}
        onClose={() => setOpenSheet(null)}
        title="레시피 정렬"
        options={SORT_OPTIONS}
        defaultValues={[activeSort]}
        onConfirm={([value]) => {
          if (value) handleSortChange(value);
          setOpenSheet(null);
        }}
      />
    </>
  );
}

/**
 * 고른 정렬·필터를 보여 주는 작은 칩(피그마 6536-8414 필터 칩: 여백 3/6, Remake/assist, 파랑 10% 배경·파란 테두리).
 * 파란색은 누를 수 있다는 뜻이라(blueprint §6) 누르면 그 시트를 연다
 */
function ConditionChip({
  label,
  sheetName,
  isOpen,
  onOpen,
}: {
  label: string;
  sheetName: string;
  isOpen: boolean;
  onOpen: () => void;
}) {
  return (
    <button
      type="button"
      className={styles.chip}
      aria-haspopup="dialog"
      aria-expanded={isOpen}
      aria-label={`${sheetName}: ${label}`}
      onClick={onOpen}
    >
      {label}
    </button>
  );
}

/**
 * 즐겨찾기 별(API 36·37). 켜짐 노랑, 꺼짐 회색.
 * 켜질 때(꺼짐 → 켜짐) 살짝 커졌다 줄어들며 뒤로 노란 고리가 퍼진다. live는 서버 응답으로 노랗게 바뀌는 순간에 맞춘다.
 * 처음 그릴 때와 끌 때는 움직이지 않는다
 */
function FavoriteStar({
  title,
  isFavorite,
  disabled,
  onToggle,
}: {
  title: string;
  isFavorite: boolean;
  disabled?: boolean;
  onToggle: () => void;
}) {
  const [popCount, setPopCount] = useState(0);
  const [wasFavorite, setWasFavorite] = useState(isFavorite);
  // 켜짐으로 바뀐 렌더에서 바로 세어 key를 바꾼다(애니메이션을 처음부터 다시 튼다)
  if (isFavorite !== wasFavorite) {
    setWasFavorite(isFavorite);
    if (isFavorite) setPopCount((count) => count + 1);
  }

  return (
    <IconButton
      icon={
        <span key={popCount} className={styles.starIcon} data-pop={popCount > 0 || undefined}>
          <StarIcon />
        </span>
      }
      label={`${title} 즐겨찾기`}
      aria-pressed={isFavorite}
      disabled={disabled}
      onClick={onToggle}
      className={styles.star}
    />
  );
}

/**
 * 저장 목록 한 줄. 저장하지 않은 레시피는 이름 옆 주황 점(피그마 6px, text/warning)이고,
 * 저장할 수 있게 북마크가 있는 생성 결과 화면(p4.1.3)으로 간다
 */
function SavedRow({ row, star }: { row: SavedRecipeRow; star: ReactNode }) {
  return (
    <li className={styles.row}>
      <Link
        href={row.saved ? recipePath(row.recipeId) : recipeResultPath(row.recipeId)}
        className={styles.rowLink}
      >
        <span className={styles.nameLine}>
          <span className={styles.name}>{row.title}</span>
          {!row.saved && (
            <>
              <span className={styles.unsavedDot} aria-hidden="true" />
              <span className={styles.srOnly}>저장하지 않은 레시피</span>
            </>
          )}
        </span>
        <IngredientSummary
          className={styles.sub}
          summary={row.ingredientSummary}
          extraCount={row.extraIngredientCount}
        />
      </Link>
      {star}
    </li>
  );
}

/** 내 공유 글 한 줄. 운영자가 숨긴 글은 제목이 없을 수 있어 "숨겨진 공유 글"로 보인다(상세에서 숨김 안내) */
function SharedRow({ row, star }: { row: MySharedRecipeRow; star: ReactNode }) {
  const isHidden = row.status === "HIDDEN";
  return (
    <li className={styles.row}>
      <Link href={sharedRecipePath(row.id)} className={styles.rowLink}>
        <span className={styles.name}>{row.title ?? "숨겨진 공유 글"}</span>
        <span className={`${styles.sub} ${styles.subClamp}`}>
          {formatMonthDay(row.sharedAt)} 공유{isHidden && " · 운영자가 숨긴 글"}
        </span>
      </Link>
      {star}
    </li>
  );
}

function emptyMessage(filter: SavedListFilter, totalCount: number): string {
  if (filter === "SHARED") return "공유한 레시피가 없어요";
  if (filter === "UNSAVED") return "저장하지 않은 레시피가 없어요";
  if (totalCount === 0) return "레시피를 추가해 주세요";
  return filter === "FAVORITE" ? "즐겨찾기한 레시피가 없어요" : "조건에 맞는 레시피가 없어요";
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
