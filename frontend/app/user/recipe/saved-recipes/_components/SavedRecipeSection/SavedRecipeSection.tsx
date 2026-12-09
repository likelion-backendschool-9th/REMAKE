"use client";

import type { ReactNode } from "react";

import { EmptyState } from "@/components/EmptyState/EmptyState";
import { ListErrorState } from "@/components/ListErrorState/ListErrorState";
import { SelectSheet } from "@/components/SelectSheet/SelectSheet";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { TextButton } from "@/components/TextButton/TextButton";
import { formatMonthDay } from "@/lib/format";

import { recipeResultPath } from "../../../../_lib/recipe-generation";
import { FavoriteStar, RecipeListRow } from "../../../_components/RecipeListRow/RecipeListRow";
import { recipePath, sharedRecipePath } from "../../../_lib/recipe";
import {
  type FavoriteTarget,
  type MySharedRecipeRow,
  SAVED_LIST_FILTER_LABEL,
  SAVED_LIST_FILTER_VALUES,
  SAVED_LIST_SORT_LABEL,
  SAVED_LIST_SORT_VALUES,
  type SavedListFilter,
  type SavedRecipeRow,
} from "../../_lib/saved-recipes";
import { type SavedRecipeSectionOptions, useSavedRecipeSection } from "./hook";

import styles from "./savedRecipeSection.module.css";

const SORT_OPTIONS = SAVED_LIST_SORT_VALUES.map((value) => ({
  value,
  label: SAVED_LIST_SORT_LABEL[value],
}));

type SavedRecipeSectionProps = SavedRecipeSectionOptions & {
  /** 필터 시트에 보일 항목. 기본은 4개 모두 */
  filterOptions?: readonly SavedListFilter[];
  /** 즐겨찾기 요청 중인 레시피 id 집합(행별 중복 클릭 방지) */
  pendingFavoriteIds?: ReadonlySet<number>;
  /** 목록 조회 실패 문구 */
  errorMessage?: string | null;
  onRetry?: () => void;
};

/**
 * 레시피 탭 아래 목록(피그마 p4.1 6535-7513): 제목 줄("사용자 레시피 N" + 오른쪽 "레시피 필터 | 레시피 정렬"), 줄(제목·재료 요약·별).
 * 필터 시트(6536-7679): 전체(기본)·즐겨찾기·공유한 글·저장하지 않은 글. 정렬 시트(6536-7819): 최신 저장순(기본)·오래된 순.
 * 기본값(전체·최신 저장순)이 아닌 값을 고르면 제목 줄 아래에 칩 줄이 생긴다(6536-8414). 칩 줄에는 정렬 칩이 늘 먼저 있고,
 * 필터가 전체가 아니면 필터 칩이 뒤에 붙는다. 칩을 누르면 그 시트가 다시 열린다(12/7 2차 테스트 반영).
 * 저장 목록 줄을 누르면 레시피 상세(p4.1.1), 별은 즐겨찾기 켜고 끄기(API 36·37).
 * 저장하지 않은 레시피(만든 뒤 3일 동안 남음, #681)는 이름 옆 빨간 "저장되지 않은 레시피" 태그이고, 누르면 저장 북마크가 있는 생성 결과(p4.1.3)로 간다.
 * 공유한 글은 같은 자리에 내 공유 글을 보이고(제목·공유 날짜), 누르면 공유 상세(p4.1.4.2)로 간다.
 * 공유한 글 줄의 별은 원본 레시피의 즐겨찾기다. 원본을 저장 목록에 두지 않은 글은 회색 별이고, 누르면 저장과 함께 즐겨찾기된다(#671).
 */
export function SavedRecipeSection({
  filterOptions = SAVED_LIST_FILTER_VALUES,
  pendingFavoriteIds,
  errorMessage = null,
  onRetry,
  ...options
}: SavedRecipeSectionProps) {
  const { list, hasNextPage = false, isFetchingNextPage = false } = options;
  // ref는 따로 꺼낸다. 한 객체로 받으면 react-hooks/refs가 렌더 중 ref 접근으로 본다
  const {
    sentinelRef,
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
  } = useSavedRecipeSection(options);

  const renderStar = (target: FavoriteTarget, title: string) => (
    <FavoriteStar
      title={title}
      isFavorite={isFavorite(target)}
      disabled={pendingFavoriteIds?.has(target.recipeId)}
      onToggle={() => handleToggleFavorite(target)}
    />
  );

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
              사용자 레시피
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
 * 저장 목록 한 줄. 저장하지 않은 레시피는 이름 옆 빨간 "저장되지 않은 레시피" 태그(피그마 6548-7125)이고,
 * 저장할 수 있게 북마크가 있는 생성 결과 화면(p4.1.3)으로 간다
 */
function SavedRow({ row, star }: { row: SavedRecipeRow; star: ReactNode }) {
  return (
    <RecipeListRow
      href={row.saved ? recipePath(row.recipeId) : recipeResultPath(row.recipeId)}
      title={row.title}
      isUnsaved={!row.saved}
      ingredientSummary={row.ingredientSummary}
      extraIngredientCount={row.extraIngredientCount}
      star={star}
    />
  );
}

/** 내 공유 글 한 줄. 운영자가 숨긴 글은 제목이 없을 수 있어 "숨겨진 공유 글"로 보인다(상세에서 숨김 안내) */
function SharedRow({ row, star }: { row: MySharedRecipeRow; star: ReactNode }) {
  const isHidden = row.status === "HIDDEN";
  return (
    <RecipeListRow
      href={sharedRecipePath(row.id)}
      title={row.title ?? "숨겨진 공유 글"}
      caption={`${formatMonthDay(row.sharedAt)} 공유${isHidden ? " · 운영자가 숨긴 글" : ""}`}
      star={star}
    />
  );
}

function emptyMessage(filter: SavedListFilter, totalCount: number): string {
  if (filter === "SHARED") return "공유한 레시피가 없어요";
  if (filter === "UNSAVED") return "저장하지 않은 레시피가 없어요";
  if (totalCount === 0) return "레시피를 추가해 주세요";
  return filter === "FAVORITE" ? "즐겨찾기한 레시피가 없어요" : "조건에 맞는 레시피가 없어요";
}
