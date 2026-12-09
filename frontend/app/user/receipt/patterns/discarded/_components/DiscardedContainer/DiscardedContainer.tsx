"use client";

import { Button } from "@/components/Button/Button";
import { EmptyState } from "@/components/EmptyState/EmptyState";
import { GroupHeader } from "@/components/GroupHeader/GroupHeader";
import { IngredientRow } from "@/components/IngredientRow/IngredientRow";
import { LoadMore } from "@/components/LoadMore/LoadMore";
import { ResultState } from "@/components/ResultState/ResultState";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { formatMonthDay, formatWon } from "@/lib/format";
import { getIngredientImage } from "@/lib/ingredients";

import { type DiscardedContainerOptions, useDiscardedContainer } from "./hook";

import styles from "./discardedContainer.module.css";

/**
 * p3.4.1 이번 달 버린 식재료. "N월에 버린 식재료" 금액(가격 있는 재료만), 버린 재료 목록(버린 날, 금액 또는 "가격 없음").
 * 금액 = 가격 × 버린 양 ÷ 처음 양(domain-rules 2). 나의 소비(p3.4)의 "N월 버린 식비"를 누르면 온다.
 * 상태: 기본 / 불러오는 중 / 그 달에 버린 재료 없음(빈 달은 200에 빈 목록) / 불러오기 실패.
 * 목록은 처음 50줄만 그리고, 스크롤이 끝에 닿으면 스피너를 잠깐(0.4초) 보인 뒤 50줄씩 더 그린다
 * (#561, 수천 건이면 이미지·DOM이 너무 많아짐).
 * 합계 금액과 "버린 재료 N"은 그 달 전체 기준이고, 달이 바뀌면 다시 50줄부터 그린다.
 */
export function DiscardedContainer(options: DiscardedContainerOptions) {
  const { discarded, loadError, visibleItems, hasMore, isAppending, showMore } =
    useDiscardedContainer(options);

  if (loadError) {
    return (
      <>
        <SubHeader
          title="버린 식재료"
          backHref="/user/receipt/patterns"
          className={styles.header}
        />
        <main className={styles.state}>
          <ResultState
            variant="error"
            title="버린 식재료를 불러오지 못했어요"
            description={loadError.message}
            action={<Button onClick={loadError.retry}>다시 시도</Button>}
          />
        </main>
      </>
    );
  }
  return (
    <>
      <SubHeader title="버린 식재료" backHref="/user/receipt/patterns" className={styles.header} />
      <main className={styles.main} aria-busy={!discarded || undefined}>
        {discarded ? (
          <>
            <div className={styles.summary}>
              <p className={styles.month}>{Number(discarded.month.slice(5, 7))}월에 버린 식재료</p>
              <p className={styles.total}>{formatWon(discarded.totalAmount)}</p>
              <p className={styles.notice}>가격을 넣은 재료만 금액에 더해져요</p>
            </div>
            <section aria-label="버린 재료 목록" className={styles.list}>
              <GroupHeader title={`버린 재료 ${discarded.items.length}`} />
              {discarded.items.length === 0 && (
                // 피그마에 빈 달 화면이 없어 안내 한 줄만 둔다(제안)
                <EmptyState className={styles.empty}>
                  {Number(discarded.month.slice(5, 7))}월에는 버린 재료가 없어요
                </EmptyState>
              )}
              <ul className={styles.items}>
                {visibleItems.map((item, index) => (
                  // 버린 기록 id가 화면 값에 없다(API 미정). 목록 순서는 바뀌지 않는다

                  <li key={index}>
                    <IngredientRow
                      name={item.name}
                      imageSrc={getIngredientImage(item.categoryCode, item.imageUrl)}
                      imageFrame="square"
                      description={`${formatMonthDay(item.discardedOn)} 버림`}
                      trailing={
                        item.amount === null || item.amount === undefined ? (
                          <span className={styles.noPrice}>가격 없음</span>
                        ) : (
                          <span className={styles.amount}>{formatWon(item.amount)}</span>
                        )
                      }
                    />
                  </li>
                ))}
              </ul>
              <LoadMore
                query={{
                  hasNextPage: hasMore,
                  isFetchingNextPage: isAppending,
                  isFetchNextPageError: false,
                  fetchNextPage: showMore,
                }}
              />
            </section>
          </>
        ) : (
          // 피그마에 스켈레톤이 없어 요약 3줄·목록 2줄 자리만 둔다
          <div className={styles.skeleton}>
            <Skeleton width="7rem" height="1.25rem" />
            <Skeleton width="6rem" height="1.875rem" />
            <Skeleton width="100%" height="4.125rem" />
            <Skeleton width="100%" height="4.125rem" />
          </div>
        )}
      </main>
    </>
  );
}
