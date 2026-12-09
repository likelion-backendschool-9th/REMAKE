"use client";

import {
  type KeyboardEvent,
  type ReactNode,
  useEffect,
  useId,
  useMemo,
  useRef,
  useState,
} from "react";
import Image from "next/image";
import Link from "next/link";

import { parseAsStringLiteral, useQueryState } from "nuqs";

import { EmptyState } from "@/components/EmptyState/EmptyState";
import { ListErrorState } from "@/components/ListErrorState/ListErrorState";
import { LoadMore } from "@/components/LoadMore/LoadMore";
import { SelectSheet } from "@/components/SelectSheet/SelectSheet";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { Tab } from "@/components/Tab/Tab";
import { TextButton } from "@/components/TextButton/TextButton";
import { Toast } from "@/components/Toast/Toast";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { TRANSITION_FORWARD } from "@/lib/nav-transition";
import { useSavedRecipesInfiniteQuery } from "@/lib/queries/recipes";
import { useMySharedRecipesQuery } from "@/lib/queries/shared-recipes";

import { recipeResultPath } from "../../../../_lib/recipe-generation";
import { IngredientSummary } from "../../../_components/IngredientSummary/IngredientSummary";
import { FavoriteStar, RecipeListRow } from "../../../_components/RecipeListRow/RecipeListRow";
import { useFavoriteToggle } from "../../../_hooks/useFavoriteToggle";
import { recipePath, sharedRecipePath } from "../../../_lib/recipe";
import {
  type FavoriteTarget,
  SAVED_LIST_SORT_LABEL,
  SAVED_LIST_SORT_VALUES,
  type SavedListSort,
  type SavedRecipeList,
  type SavedRecipeRow,
  toSavedListSortEventValue,
  toSavedRecipeList,
} from "../../../_lib/saved-recipe-list";
import {
  MY_RECIPE_EMPTY_MESSAGE,
  MY_RECIPE_LIST_TITLE,
  MY_RECIPE_TAB_LABEL,
  MY_RECIPE_TAB_VALUES,
  type MyRecipeTab,
  type MySharedRecipeCard,
  type MySharedRecipeCardList,
} from "../../_lib/my-recipes";

import styles from "./MyRecipesContainer.module.css";

const SORT_OPTIONS = SAVED_LIST_SORT_VALUES.map((value) => ({
  value,
  label: SAVED_LIST_SORT_LABEL[value],
}));

type MyRecipesContainerProps = {
  /** true면 API 33·내 공유 글 목록을 부르고 탭·정렬을 URL(?tab=·?sort=)에 둔다. 미리보기(app/dev)는 false */
  live?: boolean;
  /** 전체 레시피 목록. 즐겨찾기 탭은 여기서 즐겨찾기만 거른다. 없으면 불러오는 중. 미리보기용 */
  recipes?: SavedRecipeList;
  /** 공유 탭 카드. 없으면 불러오는 중. 미리보기용 */
  sharedCards?: MySharedRecipeCardList;
  /** 처음 탭. 미리보기용 */
  initialTab?: MyRecipeTab;
  /** 정렬 시트를 처음부터 연다. 미리보기용(p1.3.6 정렬 바텀 시트) */
  initialSortOpen?: boolean;
};

/**
 * p1.3.6 나의 레시피(계정 화면 "나의 레시피"에서 들어온다). 탭: 전체 레시피 / 공유 레시피 / 즐겨찾기.
 * 전체·즐겨찾기는 저장한 레시피(API 33 ALL·FAVORITE)를 줄로 보이고(이름·재료 요약·별), 공유는 내 공유 글을 사진 카드 2열로 보인다.
 * "레시피 정렬"은 최신 저장순(기본)·오래된 순 시트이고, 공유 탭은 같은 값을 공유 시각 순으로 바꿔 요청한다.
 * 상태: 불러오는 중 / 기본(탭 3개) / 빈 목록(피그마 없음) / 불러오기 실패 / 정렬 시트(p1.3.6-…-바텀 시트).
 */
export function MyRecipesContainer({
  live = false,
  recipes,
  sharedCards,
  initialTab = "all",
  initialSortOpen = false,
}: MyRecipesContainerProps) {
  if (live) return <LiveMyRecipes />;
  return (
    <PreviewMyRecipes
      recipes={recipes}
      sharedCards={sharedCards}
      initialTab={initialTab}
      initialSortOpen={initialSortOpen}
    />
  );
}

/** 미리보기: 샘플을 탭·정렬대로 거르고 뒤집는다(샘플은 최신 저장순). 별은 화면 안에서만 바뀐다 */
function PreviewMyRecipes({
  recipes,
  sharedCards,
  initialTab,
  initialSortOpen,
}: {
  recipes?: SavedRecipeList;
  sharedCards?: MySharedRecipeCardList;
  initialTab: MyRecipeTab;
  initialSortOpen: boolean;
}) {
  const [tab, setTab] = useState<MyRecipeTab>(initialTab);
  const [sort, setSort] = useState<SavedListSort>("SAVED_DESC");
  const [favorites, setFavorites] = useState<ReadonlyMap<number, boolean>>(() => new Map());

  const withFavorite = (row: SavedRecipeRow): SavedRecipeRow => ({
    ...row,
    favorite: favorites.get(row.recipeId) ?? row.favorite,
  });
  const ordered = <T,>(items: readonly T[]) =>
    sort === "SAVED_ASC" ? [...items].reverse() : [...items];

  const allRows = recipes ? ordered(recipes.content.map(withFavorite)) : undefined;
  const rows = tab === "favorite" ? allRows?.filter((row) => row.favorite) : allRows;
  const cards = sharedCards ? ordered(sharedCards.content) : undefined;
  const count = tab === "shared" ? sharedCards?.totalCount : rows?.length;

  return (
    <MyRecipesView
      tab={tab}
      onTabChange={setTab}
      sort={sort}
      onSortChange={setSort}
      count={count}
      rows={rows}
      cards={cards}
      onToggleFavorite={(target) =>
        setFavorites((prev) => new Map(prev).set(target.recipeId, !target.favorite))
      }
      initialSortOpen={initialSortOpen}
    />
  );
}

/**
 * 실제 라우트: 탭은 ?tab=, 정렬은 ?sort=(nuqs, 기본값이면 주소에서 뺀다). 레시피 상세에서 뒤로 오면 보던 탭·정렬로 돌아온다.
 * 전체·즐겨찾기 탭은 API 33(ALL·FAVORITE), 공유 탭은 내 공유 글 목록(SHARED_DESC·SHARED_ASC). 별은 API 36·37(E77).
 * E46 recipe_saved_list_viewed는 전체·즐겨찾기 목록이 도착할 때 보기마다 한 번 보낸다(레시피 홈 저장 목록과 같은 규칙).
 */
function LiveMyRecipes() {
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

  return (
    <MyRecipesView
      tab={tab}
      onTabChange={(next) => void setTab(next === "all" ? null : next)}
      sort={sort}
      onSortChange={(next) => void setSort(next === "SAVED_DESC" ? null : next)}
      count={isShared ? sharedQuery.data?.totalCount : savedCount}
      rows={isShared ? undefined : list?.content}
      cards={isShared ? cards : undefined}
      onToggleFavorite={toggleFavorite}
      pendingFavoriteIds={pendingFavoriteIds}
      errorMessage={
        activeQuery.isError && !hasActiveData ? getErrorMessage(activeQuery.error) : null
      }
      onRetry={() => void activeQuery.refetch()}
      isRetrying={activeQuery.isFetching}
      loadMore={hasActiveData ? <LoadMore query={activeQuery} /> : null}
      toast={
        toast.value && (
          <Toast variant="error" isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value}
          </Toast>
        )
      }
    />
  );
}

type MyRecipesViewProps = {
  tab: MyRecipeTab;
  onTabChange: (tab: MyRecipeTab) => void;
  sort: SavedListSort;
  onSortChange: (sort: SavedListSort) => void;
  /** 제목 옆 개수. 없으면 숫자를 비워 둔다(불러오는 중) */
  count?: number;
  /** 전체·즐겨찾기 탭 줄. 없으면 불러오는 중 */
  rows?: SavedRecipeRow[];
  /** 공유 탭 카드. 없으면 불러오는 중 */
  cards?: MySharedRecipeCard[];
  onToggleFavorite: (target: FavoriteTarget) => void;
  pendingFavoriteIds?: ReadonlySet<number>;
  errorMessage?: string | null;
  onRetry?: () => void;
  isRetrying?: boolean;
  /** 목록 끝 무한 스크롤(LoadMore). 미리보기는 없다 */
  loadMore?: ReactNode;
  /** 화면 아래 토스트(즐겨찾기 실패) */
  toast?: ReactNode;
  initialSortOpen?: boolean;
};

function MyRecipesView({
  tab,
  onTabChange,
  sort,
  onSortChange,
  count,
  rows,
  cards,
  onToggleFavorite,
  pendingFavoriteIds,
  errorMessage = null,
  onRetry,
  isRetrying = false,
  loadMore,
  toast,
  initialSortOpen = false,
}: MyRecipesViewProps) {
  const baseId = useId();
  const tabId = (value: MyRecipeTab) => `${baseId}-tab-${value}`;
  const panelId = `${baseId}-panel`;
  const titleId = `${baseId}-title`;
  const [isSortOpen, setIsSortOpen] = useState(initialSortOpen);
  const isShared = tab === "shared";
  const isLoaded = isShared ? cards !== undefined : rows !== undefined;
  const isEmpty = isShared ? cards?.length === 0 : rows?.length === 0;

  // 탭 사이는 ←·→·Home·End로 옮기고, 옮기면 바로 그 탭을 연다(WAI-ARIA 탭 패턴)
  const handleTabKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    const index = MY_RECIPE_TAB_VALUES.indexOf(tab);
    const last = MY_RECIPE_TAB_VALUES.length - 1;
    const nextIndex =
      event.key === "ArrowRight"
        ? (index + 1) % (last + 1)
        : event.key === "ArrowLeft"
          ? (index + last) % (last + 1)
          : event.key === "Home"
            ? 0
            : event.key === "End"
              ? last
              : null;
    if (nextIndex === null) return;
    event.preventDefault();
    const next = MY_RECIPE_TAB_VALUES[nextIndex];
    onTabChange(next);
    document.getElementById(tabId(next))?.focus();
  };

  return (
    <>
      <SubHeader title="나의 레시피" backHref="/user/setting/profile" />
      <main className={styles.main}>
        <div
          role="tablist"
          aria-label="나의 레시피 보기"
          className={styles.tabs}
          onKeyDown={handleTabKeyDown}
        >
          {MY_RECIPE_TAB_VALUES.map((value) => (
            <Tab
              key={value}
              id={tabId(value)}
              aria-controls={panelId}
              isSelected={value === tab}
              onClick={() => onTabChange(value)}
              className={styles.tab}
            >
              {MY_RECIPE_TAB_LABEL[value]}
            </Tab>
          ))}
        </div>

        <section
          role="tabpanel"
          id={panelId}
          aria-labelledby={tabId(tab)}
          aria-busy={!isLoaded || undefined}
          className={styles.panel}
        >
          <div className={styles.heading}>
            <h2 id={titleId} className={styles.title}>
              {MY_RECIPE_LIST_TITLE[tab]}
              {count !== undefined && <span className={styles.count}>{count}</span>}
            </h2>
            <TextButton
              tone="neutral"
              aria-haspopup="dialog"
              aria-expanded={isSortOpen}
              onClick={() => setIsSortOpen(true)}
            >
              레시피 정렬
            </TextButton>
          </div>

          {errorMessage && !isLoaded ? (
            <ListErrorState
              className={styles.empty}
              message={errorMessage}
              onRetry={onRetry}
              isRetrying={isRetrying}
            />
          ) : !isLoaded ? (
            isShared ? (
              <div className={styles.cards}>
                {Array.from({ length: 4 }, (_, index) => (
                  <Skeleton
                    key={index}
                    width="100%"
                    height="auto"
                    radius="0.5rem"
                    className={styles.cardSkeleton}
                  />
                ))}
              </div>
            ) : (
              <div className={styles.skeletons}>
                <Skeleton width="100%" height="2.75rem" />
                <Skeleton width="100%" height="2.75rem" />
                <Skeleton width="100%" height="2.75rem" />
              </div>
            )
          ) : isEmpty ? (
            <EmptyState className={styles.empty}>{MY_RECIPE_EMPTY_MESSAGE[tab]}</EmptyState>
          ) : isShared ? (
            <ul className={styles.cards} aria-labelledby={titleId}>
              {cards?.map((card) => (
                <SharedCard key={card.id} card={card} />
              ))}
            </ul>
          ) : (
            <ul className={styles.rows} aria-labelledby={titleId}>
              {rows?.map((row) => (
                <RecipeListRow
                  key={row.recipeId}
                  href={row.saved ? recipePath(row.recipeId) : recipeResultPath(row.recipeId)}
                  title={row.title}
                  isUnsaved={!row.saved}
                  ingredientSummary={row.ingredientSummary}
                  extraIngredientCount={row.extraIngredientCount}
                  star={
                    <FavoriteStar
                      title={row.title}
                      isFavorite={row.favorite}
                      disabled={pendingFavoriteIds?.has(row.recipeId)}
                      onToggle={() => onToggleFavorite(row)}
                    />
                  }
                />
              ))}
            </ul>
          )}
          {isLoaded && !isEmpty && loadMore}
        </section>
      </main>

      {/* 문구를 바꿔 끼우면 읽히도록 항상 그려 두는 영역(blueprint §6.3) */}
      <div className={styles.toastArea} aria-live="polite">
        {toast}
      </div>

      <SelectSheet
        isOpen={isSortOpen}
        onClose={() => setIsSortOpen(false)}
        title="레시피 정렬"
        options={SORT_OPTIONS}
        defaultValues={[sort]}
        onConfirm={([value]) => {
          if (value) onSortChange(value);
          setIsSortOpen(false);
        }}
      />
    </>
  );
}

/**
 * 공유 탭 카드(피그마 6570-6984): 정사각 사진(모서리 8, 회색 바탕) 아래 이름(Remake/content-strong)과 재료 요약.
 * 운영자가 숨긴 글은 사진·제목이 없어 회색 칸과 "숨겨진 공유 글"로 보이고, 누르면 공유 상세의 숨김 안내로 간다
 */
function SharedCard({ card }: { card: MySharedRecipeCard }) {
  const isHidden = card.status === "HIDDEN";
  return (
    <li className={styles.cardItem}>
      <Link
        href={sharedRecipePath(card.id)}
        className={styles.card}
        transitionTypes={[...TRANSITION_FORWARD]}
      >
        <span className={styles.photo}>
          {card.imageUrl && (
            // 공유 사진 API는 로그인 쿠키가 필요해 Next 이미지 최적화(서버에서 받아 옴)를 거치지 않는다
            <Image
              src={card.imageUrl}
              alt=""
              fill
              sizes="(max-width: 480px) 50vw, 14rem"
              unoptimized
              className={styles.image}
            />
          )}
        </span>
        <span className={styles.cardText}>
          <span className={styles.cardTitle}>{card.title ?? "숨겨진 공유 글"}</span>
          {card.ingredientSummary !== undefined ? (
            <IngredientSummary
              className={styles.cardSub}
              summary={card.ingredientSummary}
              extraCount={card.extraIngredientCount ?? 0}
            />
          ) : (
            isHidden && <span className={styles.cardSub}>운영자가 숨긴 글</span>
          )}
        </span>
      </Link>
    </li>
  );
}
