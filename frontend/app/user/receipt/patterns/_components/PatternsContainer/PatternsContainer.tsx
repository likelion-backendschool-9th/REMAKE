"use client";

import { type MouseEvent, type PointerEvent, useEffect, useRef, useState } from "react";
import Link from "next/link";

import { Button } from "@/components/Button/Button";
import { EmptyState } from "@/components/EmptyState/EmptyState";
import { IngredientRow } from "@/components/IngredientRow/IngredientRow";
import { ListErrorState } from "@/components/ListErrorState/ListErrorState";
import { ResultState } from "@/components/ResultState/ResultState";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { useIsClient } from "@/hooks/useIsClient";
import { todayInKst } from "@/lib/dayjs";
import { getErrorMessage } from "@/lib/error-messages";
import { track } from "@/lib/events";
import { formatFullDate, formatWon } from "@/lib/format";
import { formatAmount, getIngredientImage, getStorage } from "@/lib/ingredients";
import { TRANSITION_FORWARD } from "@/lib/nav-transition";
import { useExpenseDailyItemsQuery, useExpensePatternQuery } from "@/lib/queries/expenses";

import {
  CATEGORY_LEGEND,
  type DailyItems,
  defaultDate,
  DISCARDED_PATH,
  formatPatternAverageDiff,
  getLegend,
  monthOffset,
  monthWeeks,
  patternMonths,
  type SpendingPattern,
  toDailyItems,
  toSpendingPattern,
  WEEKDAY_LABELS,
} from "../../_lib/patterns";

import styles from "./PatternsContainer.module.css";

type PatternsContainerProps = {
  /** 실제 화면(/user/receipt/patterns)에서 켠다. 켜면 고른 달(API 25)·고른 날(API 26)을 서버에서 받고, 꺼 두면 아래 값(미리보기)만 쓴다 */
  live?: boolean;
  /** 그 달 소비(API 25). 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  pattern?: SpendingPattern;
  /** 고른 날의 품목(API 26). 없으면 그 날 목록을 불러오는 중 */
  dayItems?: DailyItems;
  /** 오늘("2026-11-24"). 미리보기용, 기본은 화면을 연 날 */
  today?: string;
};

/**
 * p3.4 나의 소비. 지난 6개월 월 탭, 버린 식비(→ p3.4.1), 그 달 지출·평균 차이, 카테고리 비율 막대 + 범례,
 * 월~일 한 주(고른 날 아래 그 날 금액), 고른 날의 "총 N원"과 품목 목록(domain-rules 3).
 * 상태: 기본(p3.4-소비 패턴) / 그 달 지출 없음(p3.4-소비 패턴-빈 달) / 그 날 소비 없음(p3.4-소비 패턴-빈 리스트) / 불러오는 중(p3.4-소비 패턴-스켈레톤).
 * 오늘 날짜는 서버와 같은 KST 날짜(todayInKst)로, 브라우저에서만 읽는다(미리 그리는 화면에서 시계를 읽지 않음, cacheComponents).
 */
export function PatternsContainer({
  live = false,
  pattern,
  dayItems,
  today: todayProp,
}: PatternsContainerProps) {
  const isClient = useIsClient();
  const today = todayProp ?? (isClient ? todayInKst() : null);

  return (
    <>
      <SubHeader title="나의 소비" backHref="/user/receipt/receipts" />
      {today ? (
        <PatternsBody live={live} pattern={pattern} dayItems={dayItems} today={today} />
      ) : (
        <main className={styles.main} aria-busy="true">
          <div className={styles.monthTabs} />
          <SummarySkeleton />
        </main>
      )}
    </>
  );
}

function PatternsBody({
  live,
  pattern,
  dayItems,
  today,
}: {
  live: boolean;
  pattern?: SpendingPattern;
  dayItems?: DailyItems;
  today: string;
}) {
  const months = patternMonths(today);
  const [month, setMonth] = useState(pattern?.month ?? months[months.length - 1]);
  // 사용자가 직접 고른 날. 없으면(처음·달을 바꾼 직후) 그 달의 기본 날(defaultDate)을 쓴다
  const [pickedDate, setPickedDate] = useState<string | null>(dayItems?.date ?? null);

  // 실제 화면: 달·날을 그때그때 서버에서 받는다. 달이 바뀌면 키가 달라 이전 달 값이 섞이지 않는다
  const patternQuery = useExpensePatternQuery(month, { enabled: live });
  const data = live
    ? patternQuery.data && toSpendingPattern(patternQuery.data)
    : pattern?.month === month
      ? pattern
      : undefined;
  const selectedDate =
    pickedDate?.startsWith(month) === true ? pickedDate : defaultDate(month, today, data);
  // 지난 달의 기본 날은 그 달 값(마지막으로 산 날)이 와야 정해지므로, 고른 날이 없으면 그 값이 올 때까지 기다린다
  const dailyQuery = useExpenseDailyItemsQuery(selectedDate, {
    enabled: live && (pickedDate !== null || data !== undefined),
  });
  const items = live
    ? dailyQuery.data && toDailyItems(dailyQuery.data)
    : dayItems?.date === selectedDate
      ? dayItems
      : undefined;
  const monthNumber = Number(month.slice(5, 7));

  // E38: 화면이 열리거나 달을 바꿨을 때 그 달 값이 오면 한 번(같은 달을 다시 받아도 다시 보내지 않음)
  const trackedMonth = useRef<string | null>(null);
  useEffect(() => {
    if (!live || !data || trackedMonth.current === month) return;
    trackedMonth.current = month;
    track("consumption_pattern_viewed", { month_offset: monthOffset(month, today) });
  }, [live, data, month, today]);

  const selectMonth = (next: string) => {
    setMonth(next);
    setPickedDate(null);
  };

  const isPatternError = live && patternQuery.isError && !data;

  return (
    <main className={styles.main} aria-busy={(!data && !isPatternError) || undefined}>
      <nav className={styles.monthTabs} aria-label="월 선택">
        {months.map((value) => (
          <button
            key={value}
            type="button"
            className={styles.monthTab}
            aria-current={value === month ? "true" : undefined}
            onClick={() => selectMonth(value)}
          >
            {Number(value.slice(5, 7))}월
          </button>
        ))}
      </nav>

      {isPatternError ? (
        // 달 값을 못 받으면 날짜 줄·그 날 품목도 의미가 없다. 월 탭은 남겨 다른 달을 고를 수 있게 한다
        <ResultState
          variant="error"
          title="소비 내역을 불러오지 못했어요"
          description={getErrorMessage(patternQuery.error)}
          action={<Button onClick={() => void patternQuery.refetch()}>다시 시도</Button>}
          className={styles.state}
        />
      ) : data ? (
        <section className={styles.summary} aria-label={`${monthNumber}월 소비`}>
          <div className={styles.summaryText}>
            {/* 버린 식비를 누르면 이번 달 버린 식재료(p3.4.1). 누를 수 있어 파랑(blueprint §6) */}
            <Link
              href={`${DISCARDED_PATH}?month=${month}`}
              className={styles.discarded}
              transitionTypes={[...TRANSITION_FORWARD]}
            >
              {monthNumber}월 버린 식비 {formatWon(data.discardedAmount)}
            </Link>
            <p className={styles.total}>{formatWon(data.totalAmount)} 지출</p>
            {data.totalAmount === 0 ? (
              // 피그마 p3.4-소비 패턴-빈 달: 평균 비교 대신 영수증 안내
              <p className={styles.average}>영수증을 찍어 식비를 관리하세요</p>
            ) : (
              data.averageDiffAmount !== null && (
                <p className={styles.average}>{formatPatternAverageDiff(data.averageDiffAmount)}</p>
              )
            )}
          </div>
          <CategoryBar categories={data.categories} />
        </section>
      ) : (
        <SummarySkeleton />
      )}

      {!isPatternError && (
        <WeekStrip
          // 값이 오면 기본 날이 정해지므로(지난 달) 새로 그려 그 날의 주로 맞춘다
          key={`${month}-${data ? "ready" : "loading"}`}
          month={month}
          today={today}
          selectedDate={selectedDate}
          dailyTotals={data?.dailyTotals}
          onSelect={setPickedDate}
        />
      )}

      {!isPatternError && (
        <section className={styles.day} aria-labelledby="pattern-day-title">
          <div className={styles.dayHeader}>
            <h2 id="pattern-day-title" className={styles.dayTitle}>
              {formatFullDate(selectedDate)}
            </h2>
            {items ? (
              items.items.length > 0 && (
                <p className={styles.dayTotal}>총 {formatWon(items.totalAmount)}</p>
              )
            ) : (
              // "총 N원"(Remake/assist, 행간 1.4)과 같은 높이
              <Skeleton width="4.75rem" height="1.05rem" />
            )}
          </div>
          {live && dailyQuery.isError && !items ? (
            // 피그마 네트워크 에러-요청 실패(6263-5162): 그 날 목록 자리(빈 리스트와 같은 곳)에 문구 + 다시 시도
            <ListErrorState
              className={styles.empty}
              message={getErrorMessage(dailyQuery.error)}
              onRetry={() => void dailyQuery.refetch()}
              isRetrying={dailyQuery.isFetching}
            />
          ) : !items ? (
            // 피그마 p3.4-소비 패턴-스켈레톤: 품목 자리 2개
            <div className={styles.itemSkeletons} aria-busy="true">
              <Skeleton width="100%" height="var(--pattern-item-height)" />
              <Skeleton width="100%" height="var(--pattern-item-height)" />
            </div>
          ) : items.items.length === 0 ? (
            // 피그마 p3.4-소비 패턴-빈 리스트
            <EmptyState className={styles.empty}>해당 날짜에는 소비가 없어요</EmptyState>
          ) : (
            <ul className={styles.items}>
              {items.items.map((item, index) => (
                // 그 날 품목은 id가 없다(API 26). 목록 순서는 바뀌지 않는다

                <li key={index}>
                  <IngredientRow
                    name={item.name}
                    imageSrc={getIngredientImage(item.categoryCode, item.imageUrl ?? undefined)}
                    imageFrame="square"
                    description={`${getStorage(item.storage).place} · ${formatAmount(item.amount, item.unit)}`}
                    trailing={<span className={styles.price}>{formatWon(item.price)}</span>}
                    className={styles.item}
                  />
                </li>
              ))}
            </ul>
          )}
        </section>
      )}
    </main>
  );
}

/** 카테고리 비율 막대(0원 카테고리는 빼고, 비율만큼 폭) + 범례 12개(피그마 순서) */
function CategoryBar({ categories }: { categories: SpendingPattern["categories"] }) {
  const shown = categories.filter((category) => category.amount > 0);
  const description = shown
    .map(
      (category) =>
        `${getLegend(category.categoryCode).label} ${Math.round(category.ratio * 100)}%`,
    )
    .join(", ");

  const empty = shown.length === 0;

  return (
    <div className={styles.chart}>
      <div
        className={styles.bar}
        data-empty={empty || undefined}
        role="img"
        aria-label={empty ? "이번 달 지출이 없어요" : `카테고리별 지출 비율: ${description}`}
      >
        {shown.map((category) => (
          <span
            key={category.categoryCode}
            className={styles.barPart}
            style={{
              flexGrow: category.ratio,
              background: getLegend(category.categoryCode).color,
            }}
          />
        ))}
      </div>
      <Legend />
    </div>
  );
}

function Legend() {
  return (
    <ul className={styles.legend} aria-hidden="true">
      {CATEGORY_LEGEND.map((item) => (
        <li key={item.code} className={styles.legendItem}>
          <span className={styles.legendSwatch} style={{ background: item.color }} />
          {item.label}
        </li>
      ))}
    </ul>
  );
}

/**
 * 월~일 날짜 줄. 좌우로 밀면 그 달의 앞·뒤 주로 넘어간다(캐러셀, 11/25 확정).
 * 주마다 한 쪽이고 scroll-snap으로 한 주씩 멈춘다. 처음엔 고른 날이 든 주를 보여 준다.
 * 고른 날은 회색 원 + 굵게, 아래에 그 날 금액(소비가 있을 때).
 * 그 달 밖의 날, 오늘 뒤의 날은 고를 수 없다(제안). 달을 바꾸면 key로 새로 그려 그 달 주로 맞춘다.
 */
function WeekStrip({
  month,
  today,
  selectedDate,
  dailyTotals,
  onSelect,
}: {
  month: string;
  today: string;
  selectedDate: string;
  dailyTotals?: SpendingPattern["dailyTotals"];
  onSelect: (date: string) => void;
}) {
  const weeks = monthWeeks(month);
  const startIndex = Math.max(
    0,
    weeks.findIndex((week) => week.includes(selectedDate)),
  );
  const selectedAmount = dailyTotals?.find((total) => total.date === selectedDate)?.amount;

  const drag = useRef<{ x: number; left: number; moved: boolean } | null>(null);
  const suppressClick = useRef(false);

  // 처음 그릴 때 한 번만 고른 날의 주로 옮긴다(넘기는 중에는 건드리지 않음)
  const scrollToStart = (track: HTMLDivElement | null) => {
    if (track && track.dataset.ready !== "true") {
      track.scrollLeft = startIndex * track.clientWidth;
      track.dataset.ready = "true";
    }
  };

  // 마우스 끌기(데스크톱). 터치·트랙패드는 브라우저 가로 스크롤이 그대로 처리한다
  const onPointerDown = (event: PointerEvent<HTMLDivElement>) => {
    if (event.pointerType !== "mouse" || event.button !== 0) return;
    // 지난 끌기 뒤에 click이 오지 않았어도 새로 누르면 다시 받는다
    suppressClick.current = false;
    drag.current = { x: event.clientX, left: event.currentTarget.scrollLeft, moved: false };
  };

  const onPointerMove = (event: PointerEvent<HTMLDivElement>) => {
    const current = drag.current;
    if (!current) return;
    const dx = event.clientX - current.x;
    // 5px 안쪽 움직임은 날 누르기로 본다
    if (!current.moved && Math.abs(dx) < 5) return;
    const track = event.currentTarget;
    if (!current.moved) {
      current.moved = true;
      track.setPointerCapture(event.pointerId);
      // 끄는 동안은 scroll-snap을 꺼야 손을 따라 움직인다
      track.dataset.dragging = "true";
    }
    track.scrollLeft = current.left - dx;
  };

  const endDrag = (event: PointerEvent<HTMLDivElement>) => {
    const current = drag.current;
    drag.current = null;
    if (!current?.moved) return;
    suppressClick.current = true;
    const track = event.currentTarget;
    const width = track.clientWidth;
    const distance = track.scrollLeft - current.left;
    // 한 주 폭의 15% 넘게 끌면 그 방향으로 한 주 넘김
    const from = Math.round(current.left / width);
    const step = Math.abs(distance) > width * 0.15 ? Math.sign(distance) : 0;
    const page = Math.min(weeks.length - 1, Math.max(0, from + step));
    const release = () => delete track.dataset.dragging;
    track.addEventListener("scrollend", release, { once: true });
    window.setTimeout(release, 600);
    track.scrollTo({ left: page * width, behavior: "smooth" });
  };

  // 끌기가 끝날 때 손을 뗀 자리의 날이 눌리지 않게 막는다
  const onClickCapture = (event: MouseEvent<HTMLDivElement>) => {
    if (!suppressClick.current) return;
    suppressClick.current = false;
    event.preventDefault();
    event.stopPropagation();
  };

  return (
    <div className={styles.week}>
      <div className={styles.weekRow} aria-hidden="true">
        {WEEKDAY_LABELS.map((label) => (
          <span key={label} className={styles.weekday}>
            {label}
          </span>
        ))}
      </div>
      <div
        ref={scrollToStart}
        className={styles.weekTrack}
        role="group"
        aria-roledescription="캐러셀"
        aria-label="날짜 선택, 좌우로 밀어 주 넘기기"
        onPointerDown={onPointerDown}
        onPointerMove={onPointerMove}
        onPointerUp={endDrag}
        onPointerCancel={endDrag}
        onClickCapture={onClickCapture}
      >
        {weeks.map((week) => (
          <div key={week[0]} className={styles.weekPage}>
            <div className={styles.weekRow}>
              {week.map((date, index) => (
                <button
                  key={date}
                  type="button"
                  className={styles.dayButton}
                  aria-pressed={date === selectedDate}
                  aria-label={`${formatFullDate(date)} ${WEEKDAY_LABELS[index]}요일`}
                  disabled={!date.startsWith(month) || date > today}
                  onClick={() => onSelect(date)}
                >
                  {Number(date.slice(8, 10))}
                </button>
              ))}
            </div>
            <div className={styles.weekRow}>
              {dailyTotals ? (
                week.map((date) => (
                  <span key={date} className={styles.dayAmount}>
                    {date === selectedDate && selectedAmount ? formatWon(selectedAmount) : null}
                  </span>
                ))
              ) : (
                <Skeleton width="100%" height="0.5rem" />
              )}
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}

/** 피그마 p3.4-소비 패턴-스켈레톤: 글 3줄 자리, 막대 자리 + 범례. 줄 높이는 본문(버린 식비·지출·평균)과 같게 */
function SummarySkeleton() {
  return (
    <div className={styles.summary} aria-busy="true">
      <div className={styles.summaryText}>
        <Skeleton width="9.375rem" height="1.05rem" />
        <Skeleton className={styles.total} width="9.375rem" height="1.575rem" />
        <Skeleton width="9.375rem" height="1.225rem" />
      </div>
      <div className={styles.chart}>
        <Skeleton width="100%" height="0.875rem" radius="0.1875rem" />
        <Legend />
      </div>
    </div>
  );
}
