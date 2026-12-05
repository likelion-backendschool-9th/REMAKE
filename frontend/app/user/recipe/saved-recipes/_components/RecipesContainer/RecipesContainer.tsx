"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";

import { ArrowRightIcon } from "@solar-icons/react/linear";
import { parseAsStringLiteral, useQueryState } from "nuqs";

import { ConfirmModal } from "@/components/ConfirmModal/ConfirmModal";
import { useLiquidGlass } from "@/components/LiquidGlass/useLiquidGlass";
import { MainHeader } from "@/components/MainHeader/MainHeader";
import { SNACKBAR_VISIBLE_MS } from "@/components/Snackbar/Snackbar";
import { Toast } from "@/components/Toast/Toast";
import { useScreen } from "@/hooks/useScreen";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import type { GlassEffect } from "@/lib/liquid-glass";
import { MAIN_TABS, NOTIFICATIONS_HREF, SETTINGS_HREF } from "@/lib/navigation";
import { useNoticeBarQuery } from "@/lib/queries/notifications";
import { useProfileQuery } from "@/lib/queries/profile";
import {
  useGenerateRecipeMutation,
  useSavedRecipesInfiniteQuery,
  useToggleFavoriteMutation,
} from "@/lib/queries/recipes";
import { useMySharedRecipesQuery } from "@/lib/queries/shared-recipes";
import { useUsageQuotasQuery } from "@/lib/queries/usage-quotas";

import { RecipeGenerationStatus } from "../../../_components/RecipeGenerationStatus/RecipeGenerationStatus";
import { RecipeQuotaSnackbar } from "../../../_components/RecipeQuotaSnackbar/RecipeQuotaSnackbar";
import { markRecipeQuotaNotice } from "../../../_lib/quota-notice";
import { CUSTOM_RECIPE_PATH, RECIPE_HOME_PATH, recipeResultPath } from "../../../_lib/recipe";
import {
  type MySharedRecipeList,
  SAVED_RECIPE_VIEW_VALUES,
  type SavedRecipeList,
  type SavedRecipeRow,
  type SavedRecipeView,
  toSavedListFilterEventValue,
  toSavedListSortEventValue,
  toSavedRecipeList,
  toSavedRecipeQuery,
  type WeeklyTopItem,
} from "../../_lib/saved-recipes";
import { SavedRecipeSection } from "../SavedRecipeSection/SavedRecipeSection";
import { WeeklyTopSection } from "../WeeklyTopSection/WeeklyTopSection";

import styles from "./RecipesContainer.module.css";

type RecipesContainerProps = {
  /** 금주의 레시피(API 49). 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  weeklyTop?: WeeklyTopItem[];
  /** 저장한 레시피(API 33). 없으면 불러오는 중 */
  savedRecipes?: SavedRecipeList;
  /** 가장 급한 알림 한 줄(API 43). 없으면 알림 띠를 그리지 않는다 */
  notice?: { message: string; unreadCount: number };
  /** 빠른 레시피 생성 모달을 처음부터 연다. 미리보기용 */
  initialQuickModalOpen?: boolean;
  /** 저장한 레시피 정렬 시트를 처음부터 연다. 미리보기용(p4.1-레시피-정렬) */
  initialSortOpen?: boolean;
  /** 저장 목록의 처음 보기. 미리보기용(p4.1-레시피-공유한 글) */
  initialSavedView?: SavedRecipeView;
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
 * p4.1 레시피. 위: 빠른·커스텀 레시피 생성 카드. 가운데: 금주의 레시피 TOP 3(전체 보기 → p4.1.4). 아래: 저장한 레시피
 * (오른쪽 위 정렬 시트: 최신 저장순·오래된 순·즐겨찾기·공유한 글, 줄을 누르면 레시피 상세).
 * 상태: 기본(p4.1-레시피) / 빠른 레시피 생성 모달 / 불러오는 중(p4.1-레시피-스켈레톤) / 빈 리스트(p4.1-레시피-빈 리스트) /
 * 생성 횟수 소진(p4.1-레시피-생성 횟수 소진: 두 카드의 화살표를 꺼진 색으로 두고, 누르면 모달·이동 대신 스낵바).
 */
export function RecipesContainer({
  weeklyTop,
  savedRecipes,
  notice,
  initialQuickModalOpen = false,
  initialSortOpen = false,
  initialSavedView,
  mySharedRecipes,
  remainingRecipes,
  isPremium: isPremiumPreview = false,
  initialQuotaSnackbar = false,
  live = false,
}: RecipesContainerProps) {
  const router = useRouter();
  const noticeBar = useNoticeBarQuery({ enabled: notice === undefined });
  const bannerNotice = notice ?? noticeBar.notice;
  const [isQuickModalOpen, setIsQuickModalOpen] = useState(initialQuickModalOpen);
  // 빠른 레시피 모달은 주소가 없는 화면이라 열린 동안 화면 코드를 바꾼다(screen_viewed, X-Screen)
  useScreen("recipe_create", isQuickModalOpen);
  const [generationError, setGenerationError] = useState<unknown>(null);
  /** 현재 화면에서 기다리고 있는 생성 요청이 있는지(이탈하면 바로 false로 풀어 즉시 재시도 가능) */
  const [isGenerating, setIsGenerating] = useState(false);
  const toast = useTimedToast<string>();
  const quotaSnackbar = useTimedToast<true>(initialQuotaSnackbar || null, SNACKBAR_VISIBLE_MS);
  const mountedRef = useRef(false);
  /** 같은 렌더 틱 중복 클릭 방지용 활성 요청 플래그 */
  const activeRef = useRef(false);
  /** 생성 요청 번호. 뒤로 가기·재시도로 번호가 바뀐 옛 요청의 응답은 무시한다 */
  const attemptRef = useRef(0);
  /** 진행 중인 AI 요청 취소용 컨트롤러 */
  const abortControllerRef = useRef<AbortController | null>(null);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
      attemptRef.current += 1;
      abortControllerRef.current?.abort();
      abortControllerRef.current = null;
      activeRef.current = false;
    };
  }, []);

  // E39에 필요한 가구원 수·재료 보충 설정(API 5). 아직 못 불렀으면 1·false
  const { data: profile } = useProfileQuery({ enabled: live });
  const generateMutation = useGenerateRecipeMutation();
  // 오늘 남은 생성 횟수(API 27). 받기 전에는 소진으로 보지 않는다(서버가 429로 막으면 소진 화면)
  const quota = useUsageQuotasQuery({ enabled: live });
  const remaining = live ? quota.data?.recipe.remaining : remainingRecipes;
  const isQuotaExhausted = remaining === 0;
  const isPremium = live ? profile?.plan === "PREMIUM" : isPremiumPreview;

  /** 횟수를 다 썼으면 생성 카드 대신 스낵바(5초). 토스트와 겹치지 않게 토스트는 내린다 */
  const showQuotaSnackbar = () => {
    toast.dismiss();
    quotaSnackbar.show(true);
  };

  const startQuickGeneration = () => {
    if (!live || activeRef.current) return;
    abortControllerRef.current?.abort();
    const controller = new AbortController();
    abortControllerRef.current = controller;
    attemptRef.current += 1;
    const attempt = attemptRef.current;
    activeRef.current = true;
    setIsGenerating(true);
    setGenerationError(null);

    track("recipe_generate_started", {
      recipe_mode: "quick",
      servings: profile?.householdSize ?? 1,
      option_count: 0,
      supplement_enabled: profile?.recipeSupplementEnabled ?? false,
    });
    generateMutation.mutate(
      { body: { mode: "QUICK" }, signal: controller.signal },
      {
        onSuccess: (data) => {
          if (!mountedRef.current || attemptRef.current !== attempt) return;
          abortControllerRef.current = null;
          activeRef.current = false;
          setIsGenerating(false);
          // 결과 화면에서 남은 횟수 토스트(0회면 스낵바)를 한 번 띄운다
          markRecipeQuotaNotice(data.id);
          router.push(recipeResultPath(data.id));
        },
        onError: (error) => {
          if (!mountedRef.current || attemptRef.current !== attempt) return;
          abortControllerRef.current = null;
          activeRef.current = false;
          setIsGenerating(false);
          setGenerationError(error);
          trackErrorShown(error);
          toast.show(getErrorMessage(error));
        },
      },
    );
  };

  /** 생성 화면에서 빠져나와 레시피 홈으로 돌아온다. 진행 중인 요청은 취소하고 바로 다시 시도할 수 있게 둔다 */
  const leaveGeneration = () => {
    attemptRef.current += 1;
    abortControllerRef.current?.abort();
    abortControllerRef.current = null;
    activeRef.current = false;
    generateMutation.reset();
    setIsGenerating(false);
    setGenerationError(null);
  };

  const isGeneratingActive = live && isGenerating;
  const hasGenerationError = live && generationError !== null;

  if (isGeneratingActive || hasGenerationError) {
    return (
      <>
        <RecipeGenerationStatus
          status={hasGenerationError ? "error" : "loading"}
          error={generationError}
          onRetry={startQuickGeneration}
          onBack={leaveGeneration}
          isPremium={isPremium}
        />
        <ToastArea message={toast.value} isLeaving={toast.isLeaving} onLeft={toast.remove} />
      </>
    );
  }

  return (
    <>
      <MainHeader
        tabs={MAIN_TABS}
        activeHref={RECIPE_HOME_PATH}
        settingsHref={SETTINGS_HREF}
        notice={bannerNotice && { ...bannerNotice, href: NOTIFICATIONS_HREF }}
        isNoticeLoading={noticeBar.isLoading}
      />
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
        {live && !savedRecipes ? (
          <LiveSavedRecipeSection onErrorToast={toast.show} />
        ) : (
          <SavedRecipeSection
            list={savedRecipes}
            sharedList={mySharedRecipes}
            initialView={initialSavedView}
            initialSortOpen={initialSortOpen}
          />
        )}
      </main>

      {/* 피그마 p4.1-레시피-빠른 레시피 생성 */}
      <ConfirmModal
        isOpen={isQuickModalOpen}
        onClose={() => setIsQuickModalOpen(false)}
        onConfirm={() => {
          if (!live) {
            setIsQuickModalOpen(false);
            return;
          }
          // 중복 클릭 방지
          if (activeRef.current) return;
          // 모달을 먼저 닫고 요청을 보낸다(blueprint §7.1)
          setIsQuickModalOpen(false);
          startQuickGeneration();
        }}
        title="빠른 레시피 생성"
        message="가구원 수와 냉장고의 재료에 맞게 레시피를 생성합니다. 레시피를 생성하면 하루 생성 횟수를 차감합니다. 생성하시겠습니까?"
        confirmLabel="생성하기"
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

/**
 * 실제 라우트용 저장 목록(API 33·36·37, 공유한 글은 내 공유 글 목록, URL 상태 ?view= nuqs, E46·E77).
 * /dev/p4 미리보기(live=false)에서는 마운트되지 않아 URL 상태나 API 호출에 영향을 주지 않는다.
 */
function LiveSavedRecipeSection({ onErrorToast }: { onErrorToast: (message: string) => void }) {
  const [view, setView] = useQueryState(
    "view",
    parseAsStringLiteral(SAVED_RECIPE_VIEW_VALUES).withDefault("SAVED_DESC"),
  );
  const isShared = view === "SHARED";
  const { filter, sort } = toSavedRecipeQuery(isShared ? "SAVED_DESC" : view);
  const [pendingFavoriteIds, setPendingFavoriteIds] = useState<ReadonlySet<number>>(
    () => new Set(),
  );
  const lastTrackedListKeyRef = useRef<string | null>(null);
  const lastTrackedErrorRef = useRef<unknown>(null);

  const savedQuery = useSavedRecipesInfiniteQuery({ filter, sort }, { enabled: !isShared });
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

  const handleToggleFavorite = (row: SavedRecipeRow) => {
    if (pendingFavoriteIds.has(row.recipeId)) return;
    const nextFavorite = !row.favorite;
    setPendingFavoriteIds((prev) => new Set(prev).add(row.recipeId));

    toggleFavoriteMutation.mutate(
      { recipeId: row.recipeId, favorite: nextFavorite },
      {
        onSuccess: (data) => {
          track("recipe_favorited", { is_favorite: data.favorite });
        },
        onError: (error) => {
          trackErrorShown(error);
          onErrorToast(getErrorMessage(error));
        },
        onSettled: () => {
          setPendingFavoriteIds((prev) => {
            const next = new Set(prev);
            next.delete(row.recipeId);
            return next;
          });
        },
      },
    );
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
      view={view}
      onViewChange={(nextView) => void setView(nextView === "SAVED_DESC" ? null : nextView)}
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
