"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import Link from "next/link";

import { ArrowRightIcon } from "@solar-icons/react/linear";
import { parseAsStringLiteral, useQueryState } from "nuqs";

import { useLiquidGlass } from "@/components/LiquidGlass/useLiquidGlass";
import { SNACKBAR_VISIBLE_MS } from "@/components/Snackbar/Snackbar";
import { Toast } from "@/components/Toast/Toast";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import type { GlassEffect } from "@/lib/liquid-glass";
import {
  useRecentRecipesQuery,
  useSavedRecipesInfiniteQuery,
  useToggleFavoriteMutation,
} from "@/lib/queries/recipes";
import { useMySharedRecipesQuery } from "@/lib/queries/shared-recipes";
import { useUsageQuotasQuery } from "@/lib/queries/usage-quotas";

import { QuickRecipeConfirmModal } from "../../../../_components/QuickRecipeConfirmModal/QuickRecipeConfirmModal";
import { RecipeGenerationStatus } from "../../../../_components/RecipeGenerationStatus/RecipeGenerationStatus";
import { TabScreenHeader } from "../../../../_components/TabScreenHeader/TabScreenHeader";
import { useQuickRecipeGeneration } from "../../../../_hooks/useQuickRecipeGeneration";
import { RecipeQuotaSnackbar } from "../../../_components/RecipeQuotaSnackbar/RecipeQuotaSnackbar";
import { CUSTOM_RECIPE_PATH, RECIPE_HOME_PATH } from "../../../_lib/recipe";
import {
  type FavoriteTarget,
  type MySharedRecipeList,
  type RecentRecipeList,
  SAVED_LIST_SORT_VALUES,
  type SavedListFilter,
  type SavedListSort,
  type SavedRecipeList,
  toSavedListFilterEventValue,
  toSavedListSortEventValue,
  toSavedRecipeList,
  type WeeklyTopItem,
} from "../../_lib/saved-recipes";
import { RecentRecipeSection } from "../RecentRecipeSection/RecentRecipeSection";
import { SavedRecipeSection } from "../SavedRecipeSection/SavedRecipeSection";
import { WeeklyTopSection } from "../WeeklyTopSection/WeeklyTopSection";

import styles from "./RecipesContainer.module.css";

type RecipesContainerProps = {
  /** 금주의 레시피(API 49). 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  weeklyTop?: WeeklyTopItem[];
  /** 저장한 레시피(API 33). 없으면 불러오는 중 */
  savedRecipes?: SavedRecipeList;
  /** 최근 생성한 미저장 레시피(3일 임시 보관). 미리보기용, 실제 화면은 GET /user/recipes/recent */
  recentRecipes?: RecentRecipeList;
  /** 최근 레시피 만료일 계산 기준 오늘 날짜(KST YYYY-MM-DD). 미리보기 고정용 */
  recentToday?: string;
  /** 가장 급한 알림 한 줄(API 43). 없으면 알림 띠를 그리지 않는다 */
  notice?: { message: string; unreadCount: number };
  /** 빠른 레시피 생성 모달을 처음부터 연다. 미리보기용 */
  initialQuickModalOpen?: boolean;
  /** 저장 목록의 필터 또는 정렬 시트를 처음부터 연다. 미리보기용(p4.1-레시피-레시피 필터·정렬) */
  initialListSheet?: "filter" | "sort";
  /** 저장 목록의 처음 필터·정렬. 미리보기용(p4.1-레시피-공유한 글, 칩) */
  initialSavedFilter?: SavedListFilter;
  initialSavedSort?: SavedListSort;
  /** 내가 공유한 글("공유한 글" 보기). 미리보기용 */
  mySharedRecipes?: MySharedRecipeList;
  /** 오늘 남은 레시피 생성 횟수. 미리보기용, 실제 화면은 API 27에서 받는다 */
  remainingRecipes?: number;
  /** 프리미엄 구독 중인지. 미리보기용, 실제 화면은 API 5 plan */
  isPremium?: boolean;
  /** 처음부터 횟수 소진 스낵바를 띄운다. 미리보기용(p4.1-레시피-생성 횟수 소진) */
  initialQuotaSnackbar?: boolean;
  /** true면 빠른 생성(API 28)과 프로필(API 5)을 실제로 부른다. 미리보기(app/dev)는 false라 요청을 보내지 않는다 */
  live?: boolean;
};

/**
 * p4.1 레시피. 위: 빠른·커스텀 레시피 생성 카드. 가운데: 금주의 레시피 TOP 3(전체 보기 → p4.1.4). 아래: 사용자 레시피
 * (오른쪽 위 레시피 필터·레시피 정렬 시트와 고른 값 칩, 줄을 누르면 레시피 상세).
 * 상태: 기본(p4.1-레시피) / 빠른 레시피 생성 모달 / 불러오는 중(p4.1-레시피-스켈레톤) / 빈 리스트(p4.1-레시피-빈 리스트) /
 * 생성 횟수 소진(p4.1-레시피-생성 횟수 소진: 두 카드의 화살표를 꺼진 색으로 두고, 누르면 모달·이동 대신 스낵바).
 */
export function RecipesContainer({
  weeklyTop,
  savedRecipes,
  recentRecipes,
  recentToday,
  notice,
  initialQuickModalOpen = false,
  initialListSheet,
  initialSavedFilter,
  initialSavedSort,
  mySharedRecipes,
  remainingRecipes,
  isPremium: isPremiumPreview = false,
  initialQuotaSnackbar = false,
  live = false,
}: RecipesContainerProps) {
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

  /** 횟수를 다 썼으면 생성 카드 대신 스낵바(5초). 토스트와 겹치지 않게 토스트는 내린다 */
  const showQuotaSnackbar = () => {
    toast.dismiss();
    quotaSnackbar.show(true);
  };

  if (generation.status !== "idle") {
    return (
      <>
        <RecipeGenerationStatus
          status={generation.status}
          error={generation.error}
          onRetry={generation.start}
          onBack={generation.leave}
          isPremium={isPremium}
        />
        <ToastArea message={toast.value} isLeaving={toast.isLeaving} onLeft={toast.remove} />
      </>
    );
  }

  return (
    <>
      <TabScreenHeader activeHref={RECIPE_HOME_PATH} notice={notice} />
      <main className={styles.main}>
        <section className={styles.hero} aria-labelledby="recipe-hero-title">
          <div className={styles.heroBackground} aria-hidden="true">
            <span className={styles.heroGlowLeft} />
            <span className={styles.heroGlowRight} />
          </div>
          <p className={styles.heroEyebrow}>소중한 시간을 아낄 수 있도록</p>
          <h1 id="recipe-hero-title" className={styles.heroTitle}>
            레시피를 만들어 드릴게요
          </h1>

          <div className={styles.generators}>
            {/* 빠른 생성: 확인 모달 → 생성(API 28, 하루 횟수 차감) */}
            {/* 횟수를 다 썼으면 화살표만 꺼진 색이고 누를 수 있다. 누르면 스낵바로 이유를 알린다 */}
            <button
              type="button"
              className={styles.generator}
              data-kind="quick"
              aria-haspopup={isQuotaExhausted ? undefined : "dialog"}
              aria-disabled={isQuotaExhausted || undefined}
              onClick={() => (isQuotaExhausted ? showQuotaSnackbar() : setIsQuickModalOpen(true))}
            >
              <GeneratorText
                label="빠른 레시피 생성"
                lines={["냉장고 재료 기반으로", "레시피 생성하기"]}
              />
            </button>
            <Link
              href={CUSTOM_RECIPE_PATH}
              className={styles.generator}
              data-kind="custom"
              aria-disabled={isQuotaExhausted || undefined}
              onClick={(event) => {
                if (!isQuotaExhausted) return;
                event.preventDefault();
                showQuotaSnackbar();
              }}
            >
              <GeneratorText
                label="커스텀 레시피 생성"
                lines={["사용자 취향 기반으로", "레시피 생성하기"]}
              />
            </Link>
          </div>
        </section>

        <WeeklyTopSection items={weeklyTop} live={live} />
        {live && !recentRecipes ? (
          <LiveRecentRecipeSection />
        ) : (
          <RecentRecipeSection list={recentRecipes} today={recentToday} />
        )}
        {live && !savedRecipes ? (
          <LiveSavedRecipeSection onErrorToast={toast.show} />
        ) : (
          <SavedRecipeSection
            list={savedRecipes}
            sharedList={mySharedRecipes}
            initialFilter={initialSavedFilter}
            initialSort={initialSavedSort}
            initialSheet={initialListSheet}
          />
        )}
      </main>

      {/* 피그마 p4.1-레시피-빠른 레시피 생성. 미리보기(live=false)에서는 요청 없이 닫기만 한다 */}
      <QuickRecipeConfirmModal
        isOpen={isQuickModalOpen}
        onClose={() => setIsQuickModalOpen(false)}
        onConfirm={() => {
          setIsQuickModalOpen(false);
          generation.start();
        }}
      />

      <ToastArea message={toast.value} isLeaving={toast.isLeaving} onLeft={toast.remove} />

      {/* 횟수 소진 스낵바: 피그마처럼 화면 아래 18 */}
      <RecipeQuotaSnackbar
        snackbar={quotaSnackbar}
        isPremium={isPremium}
        className={styles.snackbarArea}
      />
    </>
  );
}

/** 문구를 바꿔 끼우면 읽히도록 항상 그려 두는 영역(blueprint §6.3) */
function ToastArea({
  message,
  isLeaving,
  onLeft,
}: {
  message: string | null;
  isLeaving: boolean;
  onLeft: () => void;
}) {
  return (
    <div className={styles.toastArea} aria-live="polite">
      {message && (
        <Toast variant="error" isLeaving={isLeaving} onLeft={onLeft}>
          {message}
        </Toast>
      )}
    </div>
  );
}

/** 실제 라우트용 최근 생성 미저장 레시피(3일 임시 보관). 비어 있거나 실패해도 저장 목록을 가리지 않는다 */
function LiveRecentRecipeSection() {
  const recentQuery = useRecentRecipesQuery();
  return <RecentRecipeSection list={recentQuery.data} />;
}

/**
 * 실제 라우트용 저장 목록(API 33·36·37, 공유한 글은 내 공유 글 목록, URL 상태 ?filter=·?sort= nuqs, E46·E77).
 * /dev/p4 미리보기(live=false)에서는 마운트되지 않아 URL 상태나 API 호출에 영향을 주지 않는다.
 * "저장하지 않은 글" 필터는 API 33에 filter=UNSAVED가 생기면(#681) LIVE_FILTER_VALUES에 더한다.
 * 그 전에도 API가 saved=false 줄을 내려 주면 전체 보기에서 "저장되지 않은 레시피" 태그로 보인다.
 */
function LiveSavedRecipeSection({ onErrorToast }: { onErrorToast: (message: string) => void }) {
  const [listFilter, setListFilter] = useQueryState(
    "filter",
    parseAsStringLiteral(LIVE_FILTER_VALUES).withDefault("ALL"),
  );
  const [listSort, setListSort] = useQueryState(
    "sort",
    parseAsStringLiteral(SAVED_LIST_SORT_VALUES).withDefault("SAVED_DESC"),
  );
  const isShared = listFilter === "SHARED";
  const filter = listFilter === "FAVORITE" ? "FAVORITE" : "ALL";
  const sort = listSort;
  const [pendingFavoriteIds, setPendingFavoriteIds] = useState<ReadonlySet<number>>(
    () => new Set(),
  );
  const lastTrackedListKeyRef = useRef<string | null>(null);
  const lastTrackedErrorRef = useRef<unknown>(null);

  // 제목 옆 "사용자 레시피 N"은 저장 목록(API 33)의 totalCount(필터와 상관없는 전체 개수)라 공유한 글 보기에서도 저장 목록을 받는다.
  // 공유한 글은 저장 목록의 정렬과 상관없으므로 기본 보기(전체·최신 저장순, 대개 이미 받은 캐시)로 받아,
  // ?filter=SHARED로 바로 들어오거나 공유한 글에서 정렬을 바꿔도 숫자가 사라지지 않게 한다
  const savedQuery = useSavedRecipesInfiniteQuery(
    isShared ? { filter: "ALL", sort: "SAVED_DESC" } : { filter, sort },
  );
  const sharedQuery = useMySharedRecipesQuery({ enabled: isShared });
  const activeQuery = isShared ? sharedQuery : savedQuery;
  const toggleFavoriteMutation = useToggleFavoriteMutation();

  const list = useMemo<SavedRecipeList | undefined>(
    () => (savedQuery.data ? toSavedRecipeList(savedQuery.data.pages) : undefined),
    [savedQuery.data],
  );

  // E46 recipe_saved_list_viewed: 처음 목록을 보거나 보기가 바뀌어 서버 결과가 도착했을 때 1회 기록.
  // 공유한 글은 저장 목록이 아니라 보내지 않는다
  useEffect(() => {
    if (isShared || !savedQuery.isSuccess || !list) return;
    const key = `${filter}:${sort}`;
    if (lastTrackedListKeyRef.current === key) return;
    lastTrackedListKeyRef.current = key;
    track("recipe_saved_list_viewed", {
      saved_count: list.totalCount,
      list_filter: toSavedListFilterEventValue(filter),
      list_sort: toSavedListSortEventValue(sort),
    });
  }, [isShared, savedQuery.isSuccess, list, filter, sort]);

  // E03 error_shown: 목록 조회 오류 화면을 보였을 때 1회 기록
  const hasActiveData = activeQuery.data !== undefined;
  useEffect(() => {
    if (!activeQuery.isError || hasActiveData) return;
    if (lastTrackedErrorRef.current === activeQuery.error) return;
    lastTrackedErrorRef.current = activeQuery.error;
    trackErrorShown(activeQuery.error);
  }, [activeQuery.isError, activeQuery.error, hasActiveData]);

  // 저장 목록 줄과 공유한 글 줄(원본 레시피) 모두 같은 즐겨찾기 API를 쓴다
  const handleToggleFavorite = (row: FavoriteTarget) => {
    if (pendingFavoriteIds.has(row.recipeId)) return;
    const nextFavorite = !row.favorite;
    setPendingFavoriteIds((prev) => new Set(prev).add(row.recipeId));

    // 저장 목록·공유한 글 목록 캐시는 훅이 요청마다 고친다. 다른 별을 연달아 눌러도 요청마다 이벤트·오류 토스트·처리 중 표시를
    // 정리하도록 mutate의 개별 콜백(마지막 요청 것만 실행) 대신 요청마다 돌아오는 mutateAsync를 쓴다
    void toggleFavoriteMutation
      .mutateAsync({ recipeId: row.recipeId, favorite: nextFavorite })
      .then((data) => {
        track("recipe_favorited", { is_favorite: data.favorite });
      })
      .catch((error: unknown) => {
        trackErrorShown(error);
        onErrorToast(getErrorMessage(error));
      })
      .finally(() => {
        setPendingFavoriteIds((prev) => {
          const next = new Set(prev);
          next.delete(row.recipeId);
          return next;
        });
      });
  };

  const handleLoadMore = () => {
    if (!activeQuery.hasNextPage || activeQuery.isFetchingNextPage) return;
    void activeQuery.fetchNextPage().then((result) => {
      if (result.isError) {
        trackErrorShown(result.error);
        onErrorToast(getErrorMessage(result.error));
      }
    });
  };

  return (
    <SavedRecipeSection
      list={list}
      sharedList={sharedQuery.data}
      filter={listFilter}
      sort={listSort}
      filterOptions={LIVE_FILTER_VALUES}
      onFilterChange={(next) => {
        // 저장하지 않은 글은 아직 시트에 없다(LIVE_FILTER_VALUES)
        if (next !== "UNSAVED") void setListFilter(next === "ALL" ? null : next);
      }}
      onSortChange={(next) => void setListSort(next === "SAVED_DESC" ? null : next)}
      onToggleFavorite={handleToggleFavorite}
      pendingFavoriteIds={pendingFavoriteIds}
      errorMessage={activeQuery.isError ? getErrorMessage(activeQuery.error) : null}
      onRetry={() => void activeQuery.refetch()}
      hasNextPage={Boolean(activeQuery.hasNextPage)}
      isFetchingNextPage={activeQuery.isFetchingNextPage}
      onLoadMore={handleLoadMore}
    />
  );
}

/** 실제 화면 필터 항목. 저장하지 않은 글은 #681 백엔드 반영 뒤 더한다 */
const LIVE_FILTER_VALUES = [
  "ALL",
  "FAVORITE",
  "SHARED",
] as const satisfies readonly SavedListFilter[];

/** 피그마 p4.1-레시피 이동 버튼(5782:3870)의 GLASS: 굴절 0.8, 깊이 20, 빛 -45° 0.8, 분산 0.5, 흐림 4 */
const GENERATOR_ARROW_GLASS: GlassEffect = {
  refraction: 0.8,
  depth: 20,
  dispersion: 0.5,
  lightAngle: -45,
  lightIntensity: 0.8,
  frost: 4,
};

/** 생성 카드 안 글: 작은 이름, 두 줄 제목, 오른쪽 아래 화살표(리퀴드 글라스 원) */
function GeneratorText({ label, lines }: { label: string; lines: readonly [string, string] }) {
  const { ref, style, layers } = useLiquidGlass<HTMLSpanElement>(GENERATOR_ARROW_GLASS);
  return (
    <>
      <span className={styles.generatorLabel}>{label}</span>
      <span className={styles.generatorTitle}>
        {lines[0]}
        <br />
        {lines[1]}
      </span>
      <span ref={ref} className={styles.generatorArrow} style={style} aria-hidden="true">
        {layers}
        <ArrowRightIcon strokeWidth={2} />
      </span>
    </>
  );
}
