"use client";

import { useEffect, useRef, useState } from "react";

import { Button } from "@/components/Button/Button";
import { EmptyState } from "@/components/EmptyState/EmptyState";
import { GroupHeader } from "@/components/GroupHeader/GroupHeader";
import { IngredientRow } from "@/components/IngredientRow/IngredientRow";
import { LoadMore } from "@/components/LoadMore/LoadMore";
import { ResultState } from "@/components/ResultState/ResultState";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { useIsClient } from "@/hooks/useIsClient";
import { todayInKst } from "@/lib/dayjs";
import { getErrorMessage } from "@/lib/error-messages";
import { formatMonthDay, formatWon } from "@/lib/format";
import { getIngredientImage } from "@/lib/ingredients";
import { useDiscardedItemsQuery } from "@/lib/queries/expenses";

import { type DiscardedMonth, patternMonths } from "../../../_lib/patterns";

import styles from "./DiscardedContainer.module.css";

/** 한 번에 더 그리는 줄 수. 서버는 그 달 목록을 한 번에 주고(API 72, 페이지 없음) 화면만 나눠 그린다(#561) */
const PAGE_SIZE = 50;
/** 다음 줄을 붙이기 전에 스피너를 보여 주는 시간(ms). 서버 목록처럼 "더 불러온다"는 걸 알 수 있게 한다 */
const APPEND_DELAY_MS = 400;

type DiscardedContainerProps = {
  /** 실제 화면(/user/receipt/patterns/discarded)에서 켠다. 켜면 그 달 버린 식재료(API 72)를 서버에서 불러오고, 꺼 두면 아래 값(미리보기)만 쓴다 */
  live?: boolean;
  /** 주소의 ?month=("2026-11"). 최근 6개월 안이 아니거나 형식이 틀리면 이번 달로 본다 */
  month?: string;
  /** 그 달 버린 식재료. 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  discarded?: DiscardedMonth;
};

/**
 * p3.4.1 이번 달 버린 식재료. "N월에 버린 식재료" 금액(가격 있는 재료만), 버린 재료 목록(버린 날, 금액 또는 "가격 없음").
 * 금액 = 가격 × 버린 양 ÷ 처음 양(domain-rules 2). 나의 소비(p3.4)의 "N월 버린 식비"를 누르면 온다.
 * 상태: 기본 / 불러오는 중 / 그 달에 버린 재료 없음(빈 달은 200에 빈 목록) / 불러오기 실패.
 * 오늘 날짜는 서버와 같은 KST 날짜(todayInKst)로, 브라우저에서만 읽는다(cacheComponents).
 * 목록은 처음 50줄만 그리고, 스크롤이 끝에 닿으면 스피너를 잠깐(0.4초) 보인 뒤 50줄씩 더 그린다
 * (#561, 수천 건이면 이미지·DOM이 너무 많아짐).
 * 합계 금액과 "버린 재료 N"은 그 달 전체 기준이고, 달이 바뀌면 다시 50줄부터 그린다.
 */
export function DiscardedContainer({
  live = false,
  month,
  discarded: previewDiscarded,
}: DiscardedContainerProps) {
  const isClient = useIsClient();
  const today = live && isClient ? todayInKst() : null;
  // 범위 밖이거나 형식이 틀리면 month를 보내지 않는다(서버가 이번 달로 봄)
  const requestMonth = today && month && patternMonths(today).includes(month) ? month : undefined;
  const query = useDiscardedItemsQuery({ month: requestMonth, enabled: today !== null });
  const discarded = live ? query.data : previewDiscarded;
  const loadError = live && !query.data ? query.error : null;
  // 그린 줄 수는 달마다 따로 센다. 다른 달이면 처음 50줄부터
  const [shown, setShown] = useState({ month: "", count: PAGE_SIZE });
  const visibleCount = discarded && shown.month === discarded.month ? shown.count : PAGE_SIZE;
  const visibleItems = discarded ? discarded.items.slice(0, visibleCount) : [];
  const [isAppending, setIsAppending] = useState(false);
  const appendTimer = useRef<number | undefined>(undefined);
  useEffect(() => () => window.clearTimeout(appendTimer.current), []);
  const showMore = () =>
    new Promise<void>((resolve) => {
      if (!discarded || isAppending) {
        resolve();
        return;
      }
      const next = { month: discarded.month, count: visibleCount + PAGE_SIZE };
      setIsAppending(true);
      appendTimer.current = window.setTimeout(() => {
        setShown(next);
        setIsAppending(false);
        resolve();
      }, APPEND_DELAY_MS);
    });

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
            description={getErrorMessage(loadError)}
            action={<Button onClick={() => void query.refetch()}>다시 시도</Button>}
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
                  hasNextPage: visibleCount < discarded.items.length,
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
