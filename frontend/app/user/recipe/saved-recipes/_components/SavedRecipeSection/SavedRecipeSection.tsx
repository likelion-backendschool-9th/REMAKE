"use client";

import { type ReactNode, useEffect, useRef, useState } from "react";
import Link from "next/link";

import { StarIcon } from "@solar-icons/react/bold";

import { Dropdown } from "@/components/Dropdown/Dropdown";
import { EmptyState } from "@/components/EmptyState/EmptyState";
import { IconButton } from "@/components/IconButton/IconButton";
import { ListErrorState } from "@/components/ListErrorState/ListErrorState";
import { SelectSheet } from "@/components/SelectSheet/SelectSheet";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { formatMonthDay } from "@/lib/format";

import { IngredientSummary } from "../../../_components/IngredientSummary/IngredientSummary";
import { recipePath, sharedRecipePath } from "../../../_lib/recipe";
import {
  type FavoriteTarget,
  type MySharedRecipeList,
  type MySharedRecipeRow,
  SAVED_RECIPE_VIEW_LABEL,
  SAVED_RECIPE_VIEW_VALUES,
  type SavedRecipeList,
  type SavedRecipeRow,
  type SavedRecipeView,
} from "../../_lib/saved-recipes";

import styles from "./SavedRecipeSection.module.css";

const VIEW_OPTIONS = SAVED_RECIPE_VIEW_VALUES.map((value) => ({
  value,
  label: SAVED_RECIPE_VIEW_LABEL[value],
}));

type SavedRecipeSectionProps = {
  /** 저장한 레시피(API 33). 없으면 불러오는 중 */
  list?: SavedRecipeList;
  /** 내가 공유한 글(GET /user/shared-recipes/mine). "공유한 글" 보기에서만 쓴다. 없으면 불러오는 중 */
  sharedList?: MySharedRecipeList;
  /** live 모드에서 제어하는 보기(정렬 시트 항목). 없으면 미리보기용 로컬 상태를 쓴다 */
  view?: SavedRecipeView;
  /** 정렬 시트에서 고른 보기(live 모드: URL ?view=에 연결됨) */
  onViewChange?: (view: SavedRecipeView) => void;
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
  /** 처음 보기. 미리보기용(p4.1-레시피-공유한 글) */
  initialView?: SavedRecipeView;
  /** 처음부터 정렬 시트를 열어 둔다. 미리보기용(p4.1-레시피-정렬) */
  initialSortOpen?: boolean;
};

/**
 * 레시피 탭 아래 목록(피그마 p4.1 6229-4548): 제목 줄("저장한 레시피 N" + 오른쪽 정렬), 줄(제목·재료 요약·별).
 * 정렬을 누르면 "레시피 정렬" 시트(6229-4773): 최신 저장순(기본)·오래된 순·즐겨찾기·공유한 글 중 하나를 고른다(#323).
 * 저장 목록 줄을 누르면 레시피 상세(p4.1.1), 별은 즐겨찾기 켜고 끄기(API 36·37).
 * 공유한 글은 같은 자리에 내 공유 글을 최신 공유순으로 보이고(제목·공유 날짜), 누르면 공유 상세(p4.1.4.2)로 간다.
 * 공유한 글 줄의 별은 원본 레시피의 즐겨찾기다. 원본을 저장 목록에 두지 않은 글은 회색 별이고, 누르면 저장과 함께 즐겨찾기된다(#671).
 */
export function SavedRecipeSection({
  list,
  sharedList,
  view,
  onViewChange,
  onToggleFavorite,
  pendingFavoriteIds,
  errorMessage = null,
  onRetry,
  hasNextPage = false,
  isFetchingNextPage = false,
  onLoadMore,
  initialView = "SAVED_DESC",
  initialSortOpen = false,
}: SavedRecipeSectionProps) {
  const [localView, setLocalView] = useState<SavedRecipeView>(initialView);
  const [isSortOpen, setIsSortOpen] = useState(initialSortOpen);
  const [favoriteOverrides, setFavoriteOverrides] = useState<ReadonlyMap<number, boolean>>(
    () => new Map(),
  );
  const sentinelRef = useRef<HTMLDivElement | null>(null);
  const onLoadMoreRef = useRef(onLoadMore);
  const hasLoadMore = onLoadMore !== undefined;

  useEffect(() => {
    onLoadMoreRef.current = onLoadMore;
  }, [onLoadMore]);

  const isLiveControlled = onViewChange !== undefined;
  const activeView = view ?? localView;
  const isShared = activeView === "SHARED";

  const isFavorite = (target: FavoriteTarget) =>
    isLiveControlled
      ? target.favorite
      : (favoriteOverrides.get(target.recipeId) ?? target.favorite);

  // live 모드에서는 서버가 보기대로 걸러·정렬해 내려준 목록을 그대로 쓴다. 미리보기는 샘플을 여기서 거르고 뒤집는다
  const savedRows = isLiveControlled
    ? (list?.content ?? [])
    : previewRows(list?.content ?? [], activeView, isFavorite);
  const isLoaded = isShared ? sharedList !== undefined : list !== undefined;
  const totalCount = isShared ? sharedList?.totalCount : list?.totalCount;
  const rowCount = isShared ? (sharedList?.content.length ?? 0) : savedRows.length;

  const handleViewChange = (nextView: SavedRecipeView) => {
    if (onViewChange) onViewChange(nextView);
    else setLocalView(nextView);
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
      <section className={styles.section} aria-labelledby="saved-recipes-title">
        <div className={styles.heading}>
          <h2 id="saved-recipes-title" className={styles.title}>
            {isShared ? "공유한 글" : "저장한 레시피"}
            {totalCount !== undefined && <span className={styles.count}>{totalCount}</span>}
          </h2>
          <Dropdown onClick={() => setIsSortOpen(true)} aria-expanded={isSortOpen}>
            {SAVED_RECIPE_VIEW_LABEL[activeView]}
          </Dropdown>
        </div>

        {errorMessage && !isLoaded ? (
          <ListErrorState className={styles.empty} message={errorMessage} onRetry={onRetry} />
        ) : !isLoaded ? (
          <div className={styles.skeletons} aria-busy="true">
            <Skeleton width="100%" height="2.75rem" />
            <Skeleton width="100%" height="2.75rem" />
          </div>
        ) : rowCount === 0 ? (
          // 피그마 p4.1-레시피-빈 리스트. 저장 목록은 totalCount(전체 저장 수)로 전체 비어 있음과 즐겨찾기 없음을 구분한다
          <EmptyState className={styles.empty}>
            {emptyMessage(activeView, list?.totalCount ?? 0)}
          </EmptyState>
        ) : (
          <>
            <ul className={styles.rows}>
              {isShared
                ? sharedList?.content.map((row) => (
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
                    <li key={row.recipeId} className={styles.row}>
                      <Link href={recipePath(row.recipeId)} className={styles.rowLink}>
                        <span className={styles.name}>{row.title}</span>
                        <IngredientSummary
                          className={styles.sub}
                          summary={row.ingredientSummary}
                          extraCount={row.extraIngredientCount}
                        />
                      </Link>
                      {renderStar(row, row.title)}
                    </li>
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
        isOpen={isSortOpen}
        onClose={() => setIsSortOpen(false)}
        title="레시피 정렬"
        options={VIEW_OPTIONS}
        defaultValues={[activeView]}
        onConfirm={([value]) => {
          if (value) handleViewChange(value);
          setIsSortOpen(false);
        }}
      />
    </>
  );
}

/** 즐겨찾기 별(API 36·37). 켜짐 노랑, 꺼짐 회색 */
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
  return (
    <IconButton
      icon={<StarIcon />}
      label={`${title} 즐겨찾기`}
      aria-pressed={isFavorite}
      disabled={disabled}
      onClick={onToggle}
      className={styles.star}
    />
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

function emptyMessage(view: SavedRecipeView, savedTotal: number): string {
  if (view === "SHARED") return "공유한 레시피가 없어요";
  if (savedTotal === 0) return "레시피를 추가해 주세요";
  return view === "FAVORITE" ? "즐겨찾기한 레시피가 없어요" : "조건에 맞는 레시피가 없어요";
}

/** 미리보기 샘플을 보기대로 거르고 정렬한다(샘플은 최신 저장순) */
function previewRows(
  rows: SavedRecipeRow[],
  view: SavedRecipeView,
  isFavorite: (target: FavoriteTarget) => boolean,
): SavedRecipeRow[] {
  if (view === "FAVORITE") return rows.filter(isFavorite);
  if (view === "SAVED_ASC") return [...rows].reverse();
  return rows;
}
