"use client";

import { type ReactNode, useEffect, useRef, useState } from "react";
import Image from "next/image";
import Link from "next/link";

import { parseAsString, parseAsStringLiteral, useQueryState } from "nuqs";

import { Dropdown } from "@/components/Dropdown/Dropdown";
import { EmptyState } from "@/components/EmptyState/EmptyState";
import { ListErrorState } from "@/components/ListErrorState/ListErrorState";
import { LoadMore } from "@/components/LoadMore/LoadMore";
import { RankChange } from "@/components/RankChange/RankChange";
import { SearchField } from "@/components/SearchField/SearchField";
import { SelectSheet } from "@/components/SelectSheet/SelectSheet";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { TextButton } from "@/components/TextButton/TextButton";
import { useDebounce } from "@/hooks/useDebounce";
import { dayjs } from "@/lib/dayjs";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { TRANSITION_FORWARD } from "@/lib/nav-transition";
import { useSharedRankingQuery } from "@/lib/queries/shared-recipes";

import { IngredientSummary } from "../../../_components/IngredientSummary/IngredientSummary";
import { RECIPE_HOME_PATH, sharedRecipePath } from "../../../_lib/recipe";
import {
  formatSharedAgo,
  RANKING_SORT_LABEL,
  RANKING_SORT_VALUES,
  type RankingItem,
  type RankingPage,
  type RankingSort,
} from "../../_lib/shared-recipes";

import styles from "./RankingContainer.module.css";

/** 순위를 굵게 보이는 위 칸 수(피그마: 1~3위 굵게) */
const TOP_RANKS = 3;

type RankingContainerProps = {
  /** 실제 라우트만 API·URL 상태·이벤트를 사용한다. */
  live?: boolean;
  /** 랭킹(API 50). 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  ranking?: RankingPage;
  /** 처음 정렬. 미리보기용(피그마 p4.1.4-최신순), 기본 인기순 */
  initialSort?: RankingSort;
  /** 처음 검색어. 미리보기용(피그마 인풋 포커스·검색 결과 없음) */
  initialQuery?: string;
  /** 지금 시각(최신순 "N분 전"). 미리보기용, 기본은 화면을 연 시각 */
  now?: string;
  /** 처음부터 정렬 시트를 열어 둔다. 미리보기용(p4.1.4-정렬) */
  initialSortOpen?: boolean;
};

/**
 * p4.1.4 금주의 인기 레시피. 주차("11월 셋째 주"), 정렬(인기순 기본·최신순), 검색, 줄(순위·사진·제목·재료 요약 +N·순위 변동).
 * 인기순은 이번 주 유효 저장 순이며 10개씩 추가 조회(순위·변동은 첫 조회 기준으로 고정, KST 월요일 0시가 지나면 처음부터 다시 조회), 최신순은 공유 시각순이고 순위 대신 "—"·오른쪽에 공유한 시간(domain-rules 7).
 * 줄을 누르면 공유 레시피 상세(p4.1.4.1).
 * 상태: 기본 / 인풋 포커스(검색) / 최신순 / 스켈레톤(실제 라우트 처음 상태) / 검색 결과 없음.
 */
export function RankingContainer({ live = false, ...props }: RankingContainerProps) {
  return live ? <LiveRankingContainer /> : <PreviewRankingContainer {...props} />;
}

function LiveRankingContainer() {
  const [sort, setSort] = useQueryState(
    "sort",
    parseAsStringLiteral(RANKING_SORT_VALUES).withDefault("popular"),
  );
  const [query, setQuery] = useQueryState("q", parseAsString.withDefault(""));
  const typedKeyword = query.trim();
  const debouncedKeyword = useDebounce(typedKeyword);
  const keyword = typedKeyword === "" ? "" : debouncedKeyword;
  const rankingQuery = useSharedRankingQuery(sort, keyword);
  const trackedKey = useRef<string | null>(null);
  const trackedError = useRef<unknown>(null);

  useEffect(() => {
    if (!rankingQuery.data) return;
    const key = JSON.stringify([sort, keyword]);
    if (trackedKey.current === key) return;
    trackedKey.current = key;
    track("ranking_viewed", {
      ranking_view: "full",
      ranking_sort: sort,
      query_used: keyword !== "",
    });
  }, [rankingQuery.data, sort, keyword]);

  useEffect(() => {
    if (!rankingQuery.error || trackedError.current === rankingQuery.error) return;
    trackedError.current = rankingQuery.error;
    trackErrorShown(rankingQuery.error);
  }, [rankingQuery.error]);

  return (
    <RankingView
      ranking={rankingQuery.data}
      sort={sort}
      query={query}
      keyword={keyword}
      onQueryChange={(value) => void setQuery(value)}
      onSortChange={(value) => void setSort(value)}
      errorMessage={
        rankingQuery.isError && !rankingQuery.isFetchNextPageError
          ? getErrorMessage(rankingQuery.error)
          : undefined
      }
      onRetry={() => void rankingQuery.refetch()}
      isFetching={rankingQuery.isFetching}
      loadMore={
        rankingQuery.data &&
        (rankingQuery.needsRestart ? (
          <div role="status">
            <p>목록을 새로 불러와 주세요.</p>
            <TextButton tone="neutral" onClick={() => void rankingQuery.restart()}>
              처음부터 불러오기
            </TextButton>
          </div>
        ) : (
          <LoadMore query={rankingQuery} automatic={false} />
        ))
      }
    />
  );
}

function PreviewRankingContainer({
  ranking,
  initialSort = "popular",
  initialQuery = "",
  now,
  initialSortOpen,
}: Omit<RankingContainerProps, "live">) {
  const [sort, setSort] = useState<RankingSort>(initialSort);
  const [query, setQuery] = useState(initialQuery);
  const typedKeyword = query.trim();
  const debouncedKeyword = useDebounce(typedKeyword);
  const keyword = typedKeyword === "" ? "" : debouncedKeyword;
  const preview = ranking && {
    ...ranking,
    content: keyword
      ? ranking.content.filter((item) => item.title.toLowerCase().includes(keyword.toLowerCase()))
      : ranking.content,
  };
  return (
    <RankingView
      ranking={preview}
      sort={sort}
      query={query}
      keyword={keyword}
      onQueryChange={setQuery}
      onSortChange={setSort}
      now={now}
      initialSortOpen={initialSortOpen}
    />
  );
}

function RankingView({
  ranking,
  sort,
  query,
  keyword,
  onQueryChange,
  onSortChange,
  now,
  errorMessage,
  onRetry,
  isFetching = false,
  loadMore,
  initialSortOpen = false,
}: {
  ranking?: RankingPage;
  sort: RankingSort;
  query: string;
  keyword: string;
  onQueryChange: (value: string) => void;
  onSortChange: (value: RankingSort) => void;
  now?: string;
  errorMessage?: string;
  onRetry?: () => void;
  isFetching?: boolean;
  loadMore?: ReactNode;
  initialSortOpen?: boolean;
}) {
  const [isSortOpen, setIsSortOpen] = useState(initialSortOpen);
  return (
    <>
      <SubHeader backHref={RECIPE_HOME_PATH} />
      <main className={styles.main}>
        <div className={styles.heading}>
          <div className={styles.titleBlock}>
            {ranking ? (
              <p className={styles.week}>{ranking.weekLabel}</p>
            ) : (
              <Skeleton width="3.5rem" height="1rem" />
            )}
            <h1 className={styles.title}>금주의 인기 레시피</h1>
          </div>
          <Dropdown
            className={styles.sort}
            onClick={() => setIsSortOpen(true)}
            aria-expanded={isSortOpen}
          >
            {RANKING_SORT_LABEL[sort]}
          </Dropdown>
        </div>

        <SearchField
          aria-label="레시피 검색"
          placeholder="레시피를 검색해 주세요"
          value={query}
          onChange={(event) => onQueryChange(event.target.value)}
          className={styles.search}
        />

        {ranking ? (
          <>
            {errorMessage && <div role="alert">{errorMessage}</div>}
            <RankingList
              key={`${sort}:${keyword}`}
              ranking={ranking}
              sort={sort}
              keyword={keyword}
              now={now}
            />
            {loadMore}
          </>
        ) : errorMessage ? (
          <ListErrorState
            className={styles.empty}
            message={errorMessage}
            onRetry={onRetry}
            isRetrying={isFetching}
          />
        ) : (
          // 피그마 p4.1.4-이번 주 레시피 랭킹-스켈레톤: 줄 자리 2개
          <div className={styles.skeletons} aria-busy="true">
            <Skeleton width="100%" height="2.5rem" />
            <Skeleton width="100%" height="2.5rem" />
          </div>
        )}
      </main>
      <SelectSheet
        isOpen={isSortOpen}
        onClose={() => setIsSortOpen(false)}
        // 피그마 p4.1.4-이번 주 레시피 랭킹-바텀 시트(6353-4794): 제목 "정렬", 인기순·최신순 라디오 + 확인
        title="정렬"
        options={RANKING_SORT_VALUES.map((value) => ({ value, label: RANKING_SORT_LABEL[value] }))}
        defaultValues={[sort]}
        onConfirm={([value]) => {
          if (value) onSortChange(value);
          setIsSortOpen(false);
        }}
      />
    </>
  );
}

/** 값이 온 뒤의 목록. 최신순 "N분 전"을 셀 지금 시각은 이때 읽는다(cacheComponents) */
function RankingList({
  ranking,
  sort,
  keyword,
  now: nowProp,
}: {
  ranking: RankingPage;
  sort: RankingSort;
  keyword: string;
  now?: string;
}) {
  const [now] = useState(() => nowProp ?? dayjs().format());
  const rows = ranking.content;

  if (rows.length === 0) {
    // 피그마 p4.1.4-이번 주 레시피 랭킹-검색 결과 없음. 검색 없이 비었을 때 문구는 피그마에 없어 따로 둔다
    return (
      <EmptyState className={styles.empty}>
        {keyword ? `'${keyword}' 검색 결과가 없어요` : "표시할 공유 레시피가 없어요"}
      </EmptyState>
    );
  }

  return (
    <ol className={styles.rows}>
      {rows.map((item) => (
        <li key={item.id}>
          <Link
            href={sharedRecipePath(item.id, {
              from: keyword ? "search" : "ranking",
              rank: item.rank,
            })}
            className={styles.row}
            transitionTypes={[...TRANSITION_FORWARD]}
          >
            <RankCell item={item} />
            <span className={styles.photo}>
              {/* 공유 사진 API는 로그인 쿠키가 필요해 Next 이미지 최적화를 거치지 않는다 */}
              <Image
                src={item.imageUrl}
                alt=""
                fill
                sizes="2.5rem"
                unoptimized
                className={styles.image}
              />
            </span>
            <span className={styles.text}>
              <span className={styles.name}>{item.title}</span>
              <IngredientSummary
                className={styles.ingredients}
                summary={item.ingredientSummary}
                extraCount={item.extraIngredientCount}
              />
            </span>
            {sort === "latest" ? (
              <span className={styles.ago}>{formatSharedAgo(item.sharedAt, now)}</span>
            ) : (
              <ChangeCell change={item.rankChange} />
            )}
          </Link>
        </li>
      ))}
    </ol>
  );
}

/** 순위 칸: "1위"(1~3위 굵게) / 저장 0건 추가 글·최신순은 "—" */
function RankCell({ item }: { item: RankingItem }) {
  if (item.rank === null) {
    return (
      <span className={styles.rank} data-empty="">
        <span aria-hidden="true">—</span>
        <span className={styles.srOnly}>순위 없음</span>
      </span>
    );
  }
  return (
    <span className={styles.rank} data-top={item.rank <= TOP_RANKS || undefined}>
      {item.rank}위
    </span>
  );
}

/** 순위 변동 칸: 같은 주 최근 KST 정각 기준 순위 대비(#729) 상승은 파란 ↑N·하락은 빨간 ↓N, 기준 순위가 없거나 같으면 "—" */
function ChangeCell({ change }: { change: number | null }) {
  if (change === null || change === 0) {
    return (
      <span className={styles.noChange}>
        <span aria-hidden="true">—</span>
        <span className={styles.srOnly}>순위 변동 없음</span>
      </span>
    );
  }
  return (
    <RankChange
      direction={change > 0 ? "up" : "down"}
      amount={Math.abs(change)}
      className={styles.change}
    />
  );
}
