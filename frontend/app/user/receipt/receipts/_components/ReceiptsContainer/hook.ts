import { useEffect, useRef, useState } from "react";

import { useQuery } from "@tanstack/react-query";

import { receiptKeys } from "@/api/receipts";
import { todayInKst } from "@/lib/dayjs";
import { track } from "@/lib/events";

import { monthOffset, recentMonths, toReceiptMonth } from "../../_lib/receipts";
import { fetchReceiptMonth } from "./api";

/** 그 달 영수증(API 22) */
function useReceiptMonthQuery(month: string) {
  return useQuery({
    queryKey: receiptKeys.list(month),
    queryFn: () => fetchReceiptMonth(month),
  });
}

export type ReceiptMonthSelectionOptions = {
  /** 오늘("2026-11-24"). 미리보기용, 기본은 화면을 연 날(월 선택지 6개를 만든다) */
  today?: string;
  /** 처음 고른 달. 기본은 이번 달 */
  initialMonth?: string;
  /** 월 선택 시트를 처음부터 연다. 미리보기용 */
  initialMonthSheetOpen: boolean;
};

/** 고른 달과 월 선택 시트(지난 6개월). 오늘은 서버와 같은 KST 날짜로 센다 */
export function useReceiptMonthSelection({
  today: todayProp,
  initialMonth,
  initialMonthSheetOpen,
}: ReceiptMonthSelectionOptions) {
  const [today] = useState(() => todayProp ?? todayInKst());
  const [month, setMonth] = useState(() => initialMonth ?? today.slice(0, 7));
  const [isMonthSheetOpen, setIsMonthSheetOpen] = useState(initialMonthSheetOpen);

  return {
    today,
    month,
    months: recentMonths(today),
    isMonthSheetOpen,
    openMonthSheet: () => setIsMonthSheetOpen(true),
    closeMonthSheet: () => setIsMonthSheetOpen(false),
    confirmMonth: (value: string) => {
      setMonth(value);
      setIsMonthSheetOpen(false);
    },
  };
}

/**
 * 실제 화면의 목록. 이번 달부터 시작해 고른 달을 그때그때 받는다(API 22). 달이 바뀌면 쿼리 키가 달라
 * 이전 달 값이 새 달에 섞이지 않고, 새 값이 올 때까지 그 자리만 회색으로 둔다. 그 달 값이 오면 E35를 한 번 보낸다.
 */
export function useLiveReceiptMonthView(
  options: Omit<ReceiptMonthSelectionOptions, "initialMonth">,
) {
  const selection = useReceiptMonthSelection(options);
  const { month, today } = selection;
  const query = useReceiptMonthQuery(month);
  const data = query.data ? toReceiptMonth(query.data) : undefined;

  // E35: 화면이 열리거나 달을 바꿨을 때 그 달 값이 오면 한 번(같은 달을 다시 받아도 다시 보내지 않음)
  const trackedMonth = useRef<string | null>(null);
  useEffect(() => {
    if (!data || trackedMonth.current === month) return;
    trackedMonth.current = month;
    track("receipt_list_viewed", {
      month_offset: monthOffset(month, today),
      has_comparison: data.averageDiffAmount !== null,
    });
  }, [data, month, today]);

  return {
    ...selection,
    data,
    isError: query.isError && !data,
    error: query.error,
    retry: () => void query.refetch(),
  };
}
