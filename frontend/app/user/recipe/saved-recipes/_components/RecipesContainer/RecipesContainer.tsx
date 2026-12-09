"use client";

import Image from "next/image";
import Link from "next/link";

import { ArrowRightIcon } from "@solar-icons/react/linear";

import { useLiquidGlass } from "@/components/LiquidGlass/useLiquidGlass";
import { Toast } from "@/components/Toast/Toast";
import type { GlassEffect } from "@/lib/liquid-glass";
import { TRANSITION_FORWARD } from "@/lib/nav-transition";

import { QuickRecipeConfirmModal } from "../../../../_components/QuickRecipeConfirmModal/QuickRecipeConfirmModal";
import { RecipeGenerationStatus } from "../../../../_components/RecipeGenerationStatus/RecipeGenerationStatus";
import { TabScreenHeader } from "../../../../_components/TabScreenHeader/TabScreenHeader";
import { customRecipeEntryPath } from "../../../../_lib/recipe-generation";
import { RecipeQuotaSnackbar } from "../../../_components/RecipeQuotaSnackbar/RecipeQuotaSnackbar";
import { RECIPE_HOME_PATH } from "../../../_lib/recipe";
import {
  type MySharedRecipeList,
  SAVED_LIST_FILTER_VALUES,
  type SavedListFilter,
  type SavedListSort,
  type SavedRecipeList,
  type WeeklyTopItem,
} from "../../_lib/saved-recipes";
import { SavedRecipeSection } from "../SavedRecipeSection/SavedRecipeSection";
import { WeeklyTopSection } from "../WeeklyTopSection/WeeklyTopSection";
import {
  type RecipesContainerOptions,
  useLiveSavedRecipeSection,
  useRecipesContainer,
} from "./hook";

import styles from "./recipesContainer.module.css";

type RecipesContainerProps = RecipesContainerOptions & {
  /** 금주의 레시피(API 49). 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  weeklyTop?: WeeklyTopItem[];
  /** 저장한 레시피(API 33). 없으면 불러오는 중 */
  savedRecipes?: SavedRecipeList;
  /** 가장 급한 알림 한 줄(API 43). 없으면 알림 띠를 그리지 않는다 */
  notice?: { message: string; unreadCount: number };
  /** 저장 목록의 필터 또는 정렬 시트를 처음부터 연다. 미리보기용(p4.1-레시피-레시피 필터·정렬) */
  initialListSheet?: "filter" | "sort";
  /** 저장 목록의 처음 필터·정렬. 미리보기용(p4.1-레시피-공유한 글, 칩) */
  initialSavedFilter?: SavedListFilter;
  initialSavedSort?: SavedListSort;
  /** 내가 공유한 글("공유한 글" 보기). 미리보기용 */
  mySharedRecipes?: MySharedRecipeList;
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
  notice,
  initialListSheet,
  initialSavedFilter,
  initialSavedSort,
  mySharedRecipes,
  ...options
}: RecipesContainerProps) {
  const live = options.live ?? false;
  const {
    generation,
    isPremium,
    isQuotaExhausted,
    handleQuickClick,
    handleCustomClick,
    isQuickModalOpen,
    closeQuickModal,
    confirmQuickModal,
    toast,
    quotaSnackbar,
  } = useRecipesContainer(options);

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
          {/* 피그마 6589:7012 "영롱한 유리빛 번개 아이콘" 꾸밈 그림. 그라데이션 아래에 깔리고, 카드 바탕이 반투명이라 카드 너머로 비친다 */}
          <Image
            src="/images/recipe/generator-bolt.webp"
            alt=""
            width={480}
            height={480}
            className={styles.heroBolt}
          />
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
              onClick={handleQuickClick}
            >
              <GeneratorText
                label="빠른 레시피 생성"
                lines={["냉장고 재료 기반으로", "레시피 생성하기"]}
              />
            </button>
            <Link
              href={customRecipeEntryPath(RECIPE_HOME_PATH)}
              className={styles.generator}
              data-kind="custom"
              aria-disabled={isQuotaExhausted || undefined}
              transitionTypes={[...TRANSITION_FORWARD]}
              onClick={handleCustomClick}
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
            initialFilter={initialSavedFilter}
            initialSort={initialSavedSort}
            initialSheet={initialListSheet}
          />
        )}
      </main>

      {/* 피그마 p4.1-레시피-빠른 레시피 생성. 미리보기(live=false)에서는 요청 없이 닫기만 한다 */}
      <QuickRecipeConfirmModal
        isOpen={isQuickModalOpen}
        onClose={closeQuickModal}
        onConfirm={confirmQuickModal}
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
 * 실제 라우트용 저장 목록(API 33·36·37, 공유한 글은 내 공유 글 목록, URL 상태 ?filter=·?sort= nuqs, E46·E77).
 * /dev/p4 미리보기(live=false)에서는 마운트되지 않아 URL 상태나 API 호출에 영향을 주지 않는다.
 * 전체 보기와 저장하지 않은 글(filter=UNSAVED)은 생성 뒤 3일 이내 미저장 레시피를 함께 보여 주고(#681),
 * 공유한 글은 정렬 값을 SHARED_DESC·SHARED_ASC로 매핑해 요청한다.
 */
function LiveSavedRecipeSection({ onErrorToast }: { onErrorToast: (message: string) => void }) {
  const {
    list,
    sharedList,
    filter,
    sort,
    setFilter,
    setSort,
    toggleFavorite,
    pendingFavoriteIds,
    errorMessage,
    retry,
    hasNextPage,
    isFetchingNextPage,
    handleLoadMore,
  } = useLiveSavedRecipeSection(onErrorToast);

  return (
    <SavedRecipeSection
      list={list}
      sharedList={sharedList}
      filter={filter}
      sort={sort}
      filterOptions={SAVED_LIST_FILTER_VALUES}
      onFilterChange={setFilter}
      onSortChange={setSort}
      onToggleFavorite={toggleFavorite}
      pendingFavoriteIds={pendingFavoriteIds}
      errorMessage={errorMessage}
      onRetry={retry}
      hasNextPage={hasNextPage}
      isFetchingNextPage={isFetchingNextPage}
      onLoadMore={handleLoadMore}
    />
  );
}

/** 피그마 p4.1-레시피 이동 버튼(처음 5782:3870, 지금 6589:7023·6589:7030)의 GLASS: 굴절 0.8, 깊이 20, 빛 -45° 0.8, 분산 0.5, 흐림 4 */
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
