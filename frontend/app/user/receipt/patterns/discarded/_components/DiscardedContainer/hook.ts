import { useEffect, useRef, useState } from "react";

import { useQuery } from "@tanstack/react-query";

import { STALE_TIME } from "@/api/cache-policy";
import { expenseKeys } from "@/api/expenses";
import { useIsClient } from "@/hooks/useIsClient";
import { todayInKst } from "@/lib/dayjs";
import { getErrorMessage } from "@/lib/error-messages";

import { type DiscardedMonth, patternMonths } from "../../../_lib/patterns";
import { fetchDiscardedItems } from "./api";

/** 한 번에 더 그리는 줄 수. 서버는 그 달 목록을 한 번에 주고(API 72, 페이지 없음) 화면만 나눠 그린다(#561) */
const PAGE_SIZE = 50;
/** 다음 줄을 붙이기 전에 스피너를 보여 주는 시간(ms). 서버 목록처럼 "더 불러온다"는 걸 알 수 있게 한다 */
const APPEND_DELAY_MS = 400;

/**
 * 그 달 버린 식재료(API 72). month는 최근 6개월 안("2026-11"), 없으면 이번 달.
 * 재료를 버리면 달라지므로 화면을 열 때마다 새로 받는다(staleTime 0). 폐기 뒤 무효화가 닿지 않은 경우(다른 기기 등)에도 옛 목록이 남지 않는다
 */
function useDiscardedItemsQuery(options: { month?: string; enabled: boolean }) {
  return useQuery({
    queryKey: expenseKeys.discardedItems(options.month),
    queryFn: () => fetchDiscardedItems(options.month),
    staleTime: STALE_TIME.realtime,
    enabled: options.enabled,
  });
}

export type DiscardedContainerOptions = {
  /** 실제 화면(/user/receipt/patterns/discarded)에서 켠다. 켜면 그 달 버린 식재료(API 72)를 서버에서 불러오고, 꺼 두면 아래 값(미리보기)만 쓴다 */
  live?: boolean;
  /** 주소의 ?month=("2026-11"). 최근 6개월 안이 아니거나 형식이 틀리면 이번 달로 본다 */
  month?: string;
  /** 그 달 버린 식재료. 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  discarded?: DiscardedMonth;
};

/**
 * 버린 식재료 값과 나눠 그리기. 오늘 날짜는 서버와 같은 KST 날짜(todayInKst)로, 브라우저에서만 읽는다(cacheComponents).
 * 목록은 처음 50줄만 그리고, showMore를 부르면 스피너를 잠깐(0.4초) 보인 뒤 50줄씩 더 그린다(#561).
 * 달이 바뀌면 다시 50줄부터 그린다.
 */
export function useDiscardedContainer({
  live = false,
  month,
  discarded: previewDiscarded,
}: DiscardedContainerOptions) {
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

  return {
    discarded,
    /** 받지 못함. 없으면 null */
    loadError: loadError
      ? { message: getErrorMessage(loadError), retry: () => void query.refetch() }
      : null,
    visibleItems: discarded ? discarded.items.slice(0, visibleCount) : [],
    hasMore: discarded !== undefined && visibleCount < discarded.items.length,
    isAppending,
    showMore,
  };
}
