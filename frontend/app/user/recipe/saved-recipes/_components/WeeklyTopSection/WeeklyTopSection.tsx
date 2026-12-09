"use client";

import { useEffect, useRef } from "react";
import Image from "next/image";
import Link from "next/link";

import { EmptyState } from "@/components/EmptyState/EmptyState";
import { ListErrorState } from "@/components/ListErrorState/ListErrorState";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { TRANSITION_FORWARD } from "@/lib/nav-transition";
import { useWeeklyTopQuery } from "@/lib/queries/shared-recipes";

import { IngredientSummary } from "../../../_components/IngredientSummary/IngredientSummary";
import { SHARED_RECIPES_PATH, sharedRecipePath } from "../../../_lib/recipe";
import type { WeeklyTopItem } from "../../_lib/saved-recipes";

import styles from "./WeeklyTopSection.module.css";

/** 스켈레톤 카드 수(피그마 p4.1-레시피-스켈레톤) */
const SKELETON_CARDS = 3;

/**
 * 금주의 레시피(API 49): 제목·전체 보기(→ p4.1.4), 카드 최대 3장(순위·사진·제목·재료 요약 +N)을 옆으로 넘긴다.
 * items가 없으면 불러오는 중(사진 자리 회색), 0장이면 빈 상태(피그마 p4.1-레시피-빈 리스트).
 */
export function WeeklyTopSection({
  items,
  live = false,
}: {
  items?: WeeklyTopItem[];
  live?: boolean;
}) {
  return live && items === undefined ? (
    <LiveWeeklyTopSection />
  ) : (
    <WeeklyTopContent items={items} />
  );
}

function LiveWeeklyTopSection() {
  const query = useWeeklyTopQuery();
  const viewed = useRef(false);
  const trackedError = useRef<unknown>(null);
  useEffect(() => {
    if (!query.data || viewed.current) return;
    viewed.current = true;
    track("ranking_viewed", { ranking_view: "top3", ranking_sort: "popular", query_used: false });
  }, [query.data]);
  useEffect(() => {
    if (!query.error || trackedError.current === query.error) return;
    trackedError.current = query.error;
    trackErrorShown(query.error);
  }, [query.error]);
  return (
    <WeeklyTopContent
      items={query.data?.items}
      errorMessage={query.isError ? getErrorMessage(query.error) : undefined}
      onRetry={() => void query.refetch()}
      isFetching={query.isFetching}
    />
  );
}

function WeeklyTopContent({
  items,
  errorMessage,
  onRetry,
  isFetching = false,
}: {
  items?: WeeklyTopItem[];
  errorMessage?: string;
  onRetry?: () => void;
  isFetching?: boolean;
}) {
  return (
    <section className={styles.section} aria-labelledby="weekly-top-title">
      <div className={styles.header}>
        <h2 id="weekly-top-title" className={styles.title}>
          금주의 레시피
        </h2>
        <Link
          href={SHARED_RECIPES_PATH}
          className={styles.more}
          transitionTypes={[...TRANSITION_FORWARD]}
        >
          전체 보기
        </Link>
      </div>

      {errorMessage && (
        <ListErrorState
          className={styles.empty}
          message={errorMessage}
          onRetry={onRetry}
          isRetrying={isFetching}
        />
      )}
      {!items && errorMessage ? null : !items ? (
        <div className={styles.cards} aria-busy="true">
          {Array.from({ length: SKELETON_CARDS }, (_, index) => (
            <Skeleton key={index} width="8.75rem" height="8.75rem" className={styles.skeleton} />
          ))}
        </div>
      ) : items.length === 0 ? (
        <EmptyState className={styles.empty}>이번 주 순위에 오른 레시피가 아직 없어요</EmptyState>
      ) : (
        <ol className={styles.cards}>
          {items.map((item) => (
            <li key={item.id} className={styles.cardItem}>
              <Link
                href={sharedRecipePath(item.id, { from: "top3", rank: item.rank })}
                className={styles.card}
                transitionTypes={[...TRANSITION_FORWARD]}
              >
                <span className={styles.photo}>
                  {/* 공유 사진 API는 로그인 쿠키가 필요해 Next 이미지 최적화(서버에서 받아 옴)를 거치지 않는다 */}
                  <Image
                    src={item.imageUrl}
                    alt=""
                    fill
                    sizes="8.75rem"
                    unoptimized
                    className={styles.image}
                  />
                  <span className={styles.medal}>
                    <span aria-hidden="true">{item.rank}</span>
                    <span className={styles.srOnly}>{item.rank}위</span>
                  </span>
                </span>
                <span className={styles.text}>
                  <span className={styles.name}>{item.title}</span>
                  <IngredientSummary
                    className={styles.ingredients}
                    summary={item.ingredientSummary}
                    extraCount={item.extraIngredientCount}
                  />
                </span>
              </Link>
            </li>
          ))}
        </ol>
      )}
    </section>
  );
}
