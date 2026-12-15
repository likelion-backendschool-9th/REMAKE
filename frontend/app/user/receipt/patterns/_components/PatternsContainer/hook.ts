import { type MouseEvent, type PointerEvent, useEffect, useRef, useState } from "react";

import { useQuery } from "@tanstack/react-query";

import { expenseKeys } from "@/api/expenses";
import { getErrorMessage } from "@/lib/error-messages";
import { track } from "@/lib/events";

import {
  type DailyItems,
  defaultDate,
  monthOffset,
  patternMonths,
  type SpendingPattern,
  toDailyItems,
  toSpendingPattern,
} from "../../_lib/patterns";
import { fetchExpenseDailyItems, fetchExpensePattern } from "./api";

/** 그 달 소비(API 25) */
function useExpensePatternQuery(month: string, options: { enabled: boolean }) {
  return useQuery({
    queryKey: expenseKeys.pattern(month),
    queryFn: () => fetchExpensePattern(month),
    enabled: options.enabled,
  });
}

/** 그 날 소비 품목(API 26) */
function useExpenseDailyItemsQuery(date: string, options: { enabled: boolean }) {
  return useQuery({
    queryKey: expenseKeys.dailyItems(date),
    queryFn: () => fetchExpenseDailyItems(date),
    enabled: options.enabled,
  });
}

export type PatternsBodyOptions = {
  live: boolean;
  pattern?: SpendingPattern;
  dayItems?: DailyItems;
  today: string;
};

/**
 * 나의 소비 본문의 값과 동작: 고른 달(API 25)과 고른 날(API 26)을 그때그때 받고, 그 달 값이 오면 E38을 한 번 보낸다.
 * 달이 바뀌면 키가 달라 이전 달 값이 섞이지 않는다. 고른 날이 없으면(처음·달을 바꾼 직후) 그 달의 기본 날(defaultDate)을 쓴다
 */
export function usePatternsBody({ live, pattern, dayItems, today }: PatternsBodyOptions) {
  const months = patternMonths(today);
  const [month, setMonth] = useState(pattern?.month ?? months[months.length - 1]);
  // 사용자가 직접 고른 날. 없으면(처음·달을 바꾼 직후) 그 달의 기본 날(defaultDate)을 쓴다
  const [pickedDate, setPickedDate] = useState<string | null>(dayItems?.date ?? null);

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

  // E38: 화면이 열리거나 달을 바꿨을 때 그 달 값이 오면 한 번(같은 달을 다시 받아도 다시 보내지 않음)
  const trackedMonth = useRef<string | null>(null);
  useEffect(() => {
    if (!live || !data || trackedMonth.current === month) return;
    trackedMonth.current = month;
    track("consumption_pattern_viewed", { month_offset: monthOffset(month, today) });
  }, [live, data, month, today]);

  return {
    months,
    month,
    selectMonth: (next: string) => {
      setMonth(next);
      setPickedDate(null);
    },
    data,
    /** 달 값을 받지 못함. 없으면 null */
    patternError:
      live && patternQuery.isError && !data
        ? {
            message: getErrorMessage(patternQuery.error),
            retry: () => void patternQuery.refetch(),
          }
        : null,
    selectedDate,
    pickDate: setPickedDate,
    items,
    /** 그 날 품목을 받지 못함. 없으면 null */
    dayError:
      live && dailyQuery.isError && !items
        ? {
            message: getErrorMessage(dailyQuery.error),
            retry: () => void dailyQuery.refetch(),
            isRetrying: dailyQuery.isFetching,
          }
        : null,
  };
}

/**
 * 날짜 줄 캐러셀의 마우스 끌기(데스크톱). 터치·트랙패드는 브라우저 가로 스크롤이 그대로 처리한다.
 * 처음 그릴 때 한 번만 고른 날의 주(startIndex)로 옮기고, 한 주 폭의 15% 넘게 끌면 그 방향으로 한 주 넘긴다.
 * 끌기가 끝날 때 손을 뗀 자리의 날이 눌리지 않게 막는다
 */
export function useWeekStripDrag({
  startIndex,
  pageCount,
}: {
  startIndex: number;
  pageCount: number;
}) {
  const drag = useRef<{ x: number; left: number; moved: boolean } | null>(null);
  const suppressClick = useRef(false);

  return {
    // 처음 그릴 때 한 번만 고른 날의 주로 옮긴다(넘기는 중에는 건드리지 않음)
    scrollToStart: (track: HTMLDivElement | null) => {
      if (track && track.dataset.ready !== "true") {
        track.scrollLeft = startIndex * track.clientWidth;
        track.dataset.ready = "true";
      }
    },
    onPointerDown: (event: PointerEvent<HTMLDivElement>) => {
      if (event.pointerType !== "mouse" || event.button !== 0) return;
      // 지난 끌기 뒤에 click이 오지 않았어도 새로 누르면 다시 받는다
      suppressClick.current = false;
      drag.current = { x: event.clientX, left: event.currentTarget.scrollLeft, moved: false };
    },
    onPointerMove: (event: PointerEvent<HTMLDivElement>) => {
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
    },
    endDrag: (event: PointerEvent<HTMLDivElement>) => {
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
      const page = Math.min(pageCount - 1, Math.max(0, from + step));
      const release = () => delete track.dataset.dragging;
      track.addEventListener("scrollend", release, { once: true });
      window.setTimeout(release, 600);
      track.scrollTo({ left: page * width, behavior: "smooth" });
    },
    onClickCapture: (event: MouseEvent<HTMLDivElement>) => {
      if (!suppressClick.current) return;
      suppressClick.current = false;
      event.preventDefault();
      event.stopPropagation();
    },
  };
}
