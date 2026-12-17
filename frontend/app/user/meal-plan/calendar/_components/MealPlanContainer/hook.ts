import { useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import { useRouter } from "next/navigation";

import {
  type QueryClient,
  queryOptions,
  useMutation,
  useQueries,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";

import { STALE_TIME } from "@/api/cache-policy";
import { cartKeys } from "@/api/cart";
import { isApiError } from "@/api/errors";
import { type MealPlanCalendarData, type MealPlanDayData, mealPlanKeys } from "@/api/meal-plans";
import { usageQuotaKeys } from "@/api/usage-quotas";
import { SNACKBAR_VISIBLE_MS } from "@/components/Snackbar/Snackbar";
import { useProfileQuery } from "@/hooks/profile";
import { useUsageQuotasQuery } from "@/hooks/usage-quotas";
import { useIsClient } from "@/hooks/useIsClient";
import { useTimedToast } from "@/hooks/useTimedToast";
import { dayjs, todayInKst } from "@/lib/dayjs";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { pushForward } from "@/lib/nav-transition";
import { SUBSCRIPTION_HREF } from "@/lib/navigation";

import { MEAL_PLAN_SETUP_PATH } from "../../../_lib/meal-plan";
import {
  dateRelation,
  type MealPlanCalendar,
  type MealSlot,
  toMealSlot,
} from "../../_lib/calendar";
import { readMealPlanPresence, writeMealPlanPresence } from "../../_lib/meal-plan-presence";
import { deleteMealSlot, fetchMealPlanCalendar, fetchMealPlanDay, replaceMealSlot } from "./api";

/**
 * 완료 알림(?mealPlanId=)으로 들어올 때 식단표를 찾는 달 범위(오늘 달 기준).
 * 알림은 30일 보관·식단은 최대 7일이라 지난달~다다음달이면 대부분 찾고,
 * 그 밖(더 먼 과거·미래)은 시작일 대신 오늘을 연다. API 44에 시작일이 오면 그쪽으로 바꿀 수 있다
 */
const FOCUS_MONTH_OFFSETS = [-1, 0, 1, 2] as const;

export type SlotAction = "DELETE" | "REPLACE";

export type MealPlanSheet = "month" | "add";

export type ToastMessage = { variant: "success" | "error"; message: string };

/** 레시피 교체(API 42)가 실패했을 때. 기존 칸은 그대로 남고 횟수도 차감하지 않는다 */
const REPLACE_FAIL_MESSAGE = "레시피 교체에 실패했어요";
const REPLACE_NO_INGREDIENTS_MESSAGE = "재료가 부족해 레시피 변경에 실패했어요";

function replaceFailureMessage(error: unknown): string {
  if (!isApiError(error)) return REPLACE_FAIL_MESSAGE;
  if (error.code === "MEAL_PLAN_NO_INGREDIENTS") return REPLACE_NO_INGREDIENTS_MESSAGE;
  if (error.code === "GENERATION_LIMIT_EXCEEDED") return getErrorMessage(error);
  return REPLACE_FAIL_MESSAGE;
}

/**
 * 하루 식단 시트 높이(피그마 p5-식단표 5782-4795, p5-식단표-바텀 시트 높이).
 * 접힘: 메인 헤더 아래 25에 날짜 줄과 달력이 오고, 달력 아래 30부터 화면 끝까지.
 * 펼침: 메인 헤더 아래부터 화면 끝까지.
 * 헤더(알림 띠 유무)와 달력(5주·6주) 높이가 바뀌므로 그려진 위치를 재서 정한다.
 * 화면이 낮아 접힌 높이가 너무 작아지면 손잡이·제목·식단 한 줄(129)은 보이게 둔다.
 */
const SHEET_GAP_BELOW_CALENDAR = 30;
const SHEET_MIN_COLLAPSED = "8.0625rem";
/** 재기 전(첫 그리기 전 한순간) 값: 피그마 360×800 기준 */
const SHEET_FALLBACK = { collapsed: "15.6875rem", expanded: "calc(100dvh - 9.5rem)" };

/**
 * 월별 달력(API 39) 조회 옵션. useQuery·useQueries가 같은 키·함수를 쓰게 한곳에서 둔다.
 * 식단표 생성이 끝나면 알림으로 알 수 있을 뿐 화면이 기다리지 않으므로 오래 두지 않는다(30초). 같은 달을 화면 안에서
 * 두 곳이 함께 읽을 때(처음 달·알림 진입) 한 번만 받게 0이 아니라 30초로 둔다. 생성 접수 뒤에는 무효화한다
 */
function mealPlanCalendarQueryOptions(month: string) {
  return queryOptions({
    queryKey: mealPlanKeys.calendar(month),
    queryFn: () => fetchMealPlanCalendar(month),
    staleTime: STALE_TIME.short,
  });
}

/** 월별 달력(API 39). month는 "2026-11" */
function useMealPlanCalendarQuery(month: string | null, enabled: boolean) {
  return useQuery({
    ...mealPlanCalendarQueryOptions(month ?? ""),
    enabled: enabled && month !== null,
  });
}

/**
 * 여러 달 달력을 한꺼번에 받는다(완료 알림 ?mealPlanId=로 시작일을 찾을 때).
 * months 순서대로 받으며, 같은 옵션을 useMealPlanCalendarQuery와 공유한다
 */
function useMealPlanCalendarQueries(months: string[]) {
  return useQueries({
    queries: months.map((month) => mealPlanCalendarQueryOptions(month)),
  });
}

/** 날짜별 끼니(API 40). date는 "2026-11-17". 칸이 없으면 slots가 빈 목록 */
function useMealPlanDayQuery(date: string | null, enabled: boolean) {
  return useQuery({
    queryKey: mealPlanKeys.day(date ?? ""),
    queryFn: () => fetchMealPlanDay(date ?? ""),
    enabled: enabled && date !== null,
    staleTime: STALE_TIME.short,
  });
}

/** 칸이 이미 없거나 지난 날이 됐으면(다른 기기에서 지움, 자정이 지남) 화면의 식단이 오래된 것이라 다시 받는다 */
function isStaleSlotError(error: unknown) {
  return (
    isApiError(error) && (error.code === "SLOT_NOT_FOUND" || error.code === "PAST_DATE_NOT_ALLOWED")
  );
}

type DaySlot = MealPlanDayData["slots"][number];

/** 칸 삭제로 캐시에서 뺀 것. 실패하면 그 칸(과 그날이 비어 지운 달력 표시)만 되돌린다 */
type RemovedSlot = {
  date: string;
  index: number;
  slot: DaySlot;
  /** 그날 마지막 칸이라 달력의 식단 있는 날에서 그 날짜를 뺐는지 */
  clearedDate: boolean;
};

/** 날짜별 끼니 캐시에서 slotId 칸을 빼고, 그날이 비면 달력의 식단 있는 날에서도 뺀다 */
function removeMealSlot(queryClient: QueryClient, slotId: number): RemovedSlot[] {
  const removed: RemovedSlot[] = [];
  for (const [queryKey, data] of queryClient.getQueriesData<MealPlanDayData>({
    queryKey: mealPlanKeys.days(),
  })) {
    const index = data?.slots.findIndex((slot) => slot.slotId === slotId) ?? -1;
    if (!data || index < 0) continue;
    const slots = data.slots.filter((slot) => slot.slotId !== slotId);
    queryClient.setQueryData<MealPlanDayData>(queryKey, { ...data, slots });
    const clearedDate = slots.length === 0;
    if (clearedDate) setDateWithMeals(queryClient, data.date, false);
    removed.push({ date: data.date, index, slot: data.slots[index], clearedDate });
  }
  return removed;
}

/** removeMealSlot으로 뺀 칸을 원래 자리에 다시 넣는다. 그사이 다시 받은 값에 이미 있으면 넣지 않는다 */
function restoreMealSlot(queryClient: QueryClient, removed: readonly RemovedSlot[]) {
  for (const { date, index, slot, clearedDate } of removed) {
    queryClient.setQueryData<MealPlanDayData>(mealPlanKeys.day(date), (prev) => {
      if (!prev || prev.slots.some((item) => item.slotId === slot.slotId)) return prev;
      const slots = [...prev.slots];
      slots.splice(index, 0, slot);
      return { ...prev, slots };
    });
    if (clearedDate) setDateWithMeals(queryClient, date, true);
  }
}

/** 그 날짜가 든 달의 달력 캐시에서 "식단 있는 날"을 켜고 끈다(날짜 순 유지) */
function setDateWithMeals(queryClient: QueryClient, date: string, hasMeals: boolean) {
  queryClient.setQueryData<MealPlanCalendarData>(
    mealPlanKeys.calendar(date.slice(0, 7)),
    (prev) => {
      if (!prev || prev.datesWithMeals.includes(date) === hasMeals) return prev;
      const datesWithMeals = hasMeals
        ? [...prev.datesWithMeals, date].sort()
        : prev.datesWithMeals.filter((item) => item !== date);
      return { ...prev, datesWithMeals };
    },
  );
}

/**
 * 식단 칸 삭제(API 41). 지울 칸을 화면이 알므로 누르자마자 캐시에서 빼고(그날이 비면 달력 표시도),
 * 실패하면 그 칸만 되돌린다. 칸이 이미 없으면(SLOT_NOT_FOUND) 되돌리지 않고 다시 받는다.
 * 성공하면 식단표 쿼리를 모두 다시 받는다. 이 칸에서 담긴 장바구니 항목 중 바꾸지 않은 것은
 * 서버가 함께 지워서(#91) 장바구니도 다시 받는다
 */
function useDeleteMealSlotMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: deleteMealSlot,
    onMutate: async (slotId) => {
      // 먼저 시작한 조회가 지운 칸을 되살리지 않도록 취소한다
      await queryClient.cancelQueries({ queryKey: mealPlanKeys.all });
      return { removed: removeMealSlot(queryClient, slotId) };
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: cartKeys.all });
      void queryClient.invalidateQueries({ queryKey: mealPlanKeys.all });
    },
    onError: (error, _slotId, context) => {
      const alreadyGone = isApiError(error) && error.code === "SLOT_NOT_FOUND";
      if (context && !alreadyGone) restoreMealSlot(queryClient, context.removed);
      if (isStaleSlotError(error))
        void queryClient.invalidateQueries({ queryKey: mealPlanKeys.all });
    },
  });
}

/** 식단 칸 레시피 교체(API 42). 장바구니·남은 횟수·식단표를 다시 받는다 */
function useReplaceMealSlotMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: replaceMealSlot,
    // 새 레시피 이름이 올 때까지 기다려 끝낸다(스피너가 사라진 뒤 옛 이름이 잠깐 보이지 않게)
    onSuccess: async () => {
      void queryClient.invalidateQueries({ queryKey: cartKeys.all });
      void queryClient.invalidateQueries({ queryKey: usageQuotaKeys.all });
      await queryClient.invalidateQueries({ queryKey: mealPlanKeys.all });
    },
    onError: (error) => {
      if (isStaleSlotError(error))
        void queryClient.invalidateQueries({ queryKey: mealPlanKeys.all });
    },
  });
}

/**
 * 실제 화면: 이번 달 달력(API 39)과 남은 횟수(API 27)를 받고, 어떤 화면을 그릴지와 처음 고를 날짜를 정한다.
 * 완료 알림에서 왔으면(focusMealPlanId) 지난달~다다음달 달력에서 그 식단표의 시작일을 고른다.
 * 오늘은 서버와 같은 KST 날짜로 센다. 빈 화면 진입 이벤트(E56)도 여기서 보낸다.
 */
export function useLiveMealPlan(focusMealPlanId: number | null) {
  const [today] = useState(() => todayInKst());
  const currentMonth = today.slice(0, 7);
  const focus = focusMealPlanId;
  // 알림 진입이면 여러 달을 한꺼번에, 아니면 이번 달만 받는다
  const monthsToLoad =
    focus !== null
      ? FOCUS_MONTH_OFFSETS.map((offset) =>
          dayjs(`${currentMonth}-01`).add(offset, "month").format("YYYY-MM"),
        )
      : [currentMonth];
  const calendars = useMealPlanCalendarQueries(monthsToLoad);
  const currentIndex = monthsToLoad.indexOf(currentMonth);
  const current = calendars[currentIndex] ?? calendars[0];
  const quota = useUsageQuotasQuery();
  const profile = useProfileQuery();
  const router = useRouter();
  // 이 기기에서 마지막으로 본 식단표 유무. 화면을 미리 그릴 때·하이드레이션 중에는 읽지 않는다(서버와 같은 모양)
  const isClient = useIsClient();
  const presenceHint = useMemo(() => (isClient ? readMealPlanPresence() : null), [isClient]);
  const hasAnyMealPlan = current.data?.hasAnyMealPlan;
  useEffect(() => {
    if (hasAnyMealPlan !== undefined) writeMealPlanPresence(hasAnyMealPlan);
  }, [hasAnyMealPlan]);

  // E56: 빈 화면도 이번 달 달력을 받았을 때 한 번(QA MEAL-34, has_plan false). 달력 화면은 MealPlanBody가 달마다 보낸다
  const emptyViewTrackedRef = useRef(false);
  const currentData = current.data;
  useEffect(() => {
    if (!currentData || currentData.hasAnyMealPlan || emptyViewTrackedRef.current) return;
    emptyViewTrackedRef.current = true;
    track("meal_calendar_viewed", {
      month_offset: 0,
      has_plan: currentData.datesWithMeals.length > 0,
    });
  }, [currentData]);

  const focused =
    focus === null
      ? undefined
      : calendars
          .map((query) => query.data?.periods.find((period) => period.mealPlanId === focus))
          .find((period) => period !== undefined);
  const focusedCalendar =
    focus === null
      ? undefined
      : calendars.find((query) => query.data?.periods.some((period) => period.mealPlanId === focus))
          ?.data;

  // 전에 받아 둔 값이 있으면 다시 받기에 실패해도 그 값(식단표 또는 빈 화면)을 그대로 보인다
  if (current.isError && !current.data) {
    // 처음부터 받지 못했으면 식단표가 있는지 모른다. 달력 칸은 날짜만으로 그릴 수 있어 이번 달 달력(식단 띠 없이)은 그대로 두고,
    // 하루 식단 시트에만 피그마 네트워크 에러-요청 실패(6263-5162) 문구 + 다시 시도를 둔다
    const emptyCalendar: MealPlanCalendar = {
      month: currentMonth,
      periods: [],
      datesWithMeals: [],
    };
    return {
      view: "error",
      today,
      calendar: emptyCalendar,
      loadError: {
        message: getErrorMessage(current.error),
        onRetry: () => void current.refetch(),
        isRetrying: current.isFetching,
      },
    } as const;
  }
  // 식단표를 한 번도 만들지 않았으면 빈 화면(피그마 p5-빈 리스트). 응답 전이라도 이 기기에서 마지막으로 본 값이 "없음"이면
  // 빈 화면을 먼저 그린다(알림 진입은 식단표가 있으니 제외). 응답 전후 모두 같은 자리의 같은 컴포넌트라 응답이 와도 다시 그리지 않아
  // 그림이 올라오는 움직임도 한 번만 보인다. 한 번이라도 받지 못했으면(다시 시도 중) 미리 그리지 않는다. 다시 받는 동안
  // 상태가 pending으로 돌아가 에러 화면 → 빈 화면 → 에러 화면으로 오가지 않게 한다(PR #705 리뷰)
  const isEmpty = current.data
    ? !current.data.hasAnyMealPlan
    : focus === null && presenceHint === false && current.errorUpdateCount === 0;
  if (isEmpty) {
    return {
      view: "empty",
      remaining: quota.data?.mealPlan.remaining,
      onCreate: () => router.push(MEAL_PLAN_SETUP_PATH),
    } as const;
  }
  // 알림 진입은 찾는 달이 모두 올 때까지 기다린다(못 찾으면 오늘로 연다)
  if (!current.data || (focus !== null && calendars.some((query) => query.isPending))) {
    return { view: "loading" } as const;
  }

  return {
    view: "ready",
    today,
    calendar: focusedCalendar ?? current.data,
    initialDate: focused?.startDate ?? today,
    remainingPlans: quota.data?.mealPlan.remaining,
    isPremium: profile.data?.plan === "PREMIUM",
  } as const;
}

export type MealPlanBodyOptions = {
  calendar: MealPlanCalendar;
  /** 날짜별 식단(API 40). 키는 "2026-11-17" */
  slotsByDate?: Record<string, MealSlot[]>;
  /**
   * 식단표를 한 번이라도 만들었는지(API 39 hasAnyMealPlan). false면 달력 대신 빈 화면(피그마 p5-빈 리스트).
   * 식단표가 있는데 이번(또는 고른) 달에만 없으면 빈 화면 없이 달력을 그대로 보인다(피그마 5891-6495).
   */
  hasMealPlans?: boolean;
  /**
   * 이번 달에 남은 식단표 생성 횟수(API 27). 0이면 시트의 +를 꺼진 색으로 두고 제목 아래 안내를 보이며,
   * +를 누르면 추가 시트 대신 스낵바를 띄운다. 받기 전(없음)에는 소진으로 보지 않는다
   */
  remainingPlans?: number;
  /** 오늘("2026-11-17"). 미리보기용, 기본은 화면을 연 날 */
  today?: string;
  /** 처음 고른 날짜. 미리보기용, 기본은 오늘 */
  initialDate?: string;
  /** 처음부터 열어 둘 시트. 미리보기용 */
  initialSheet?: MealPlanSheet | null;
  /** 처음부터 ⋮ 시트를 열 식단 id. 미리보기용(p5-식단표-케밥 클릭) */
  initialSlotMenuId?: number;
  /** 처음부터 횟수 소진 스낵바를 띄운다. 미리보기용(p5-식단표-식단표 횟수 모두 소진) */
  initialQuotaSnackbar?: boolean;
  /** 처음부터 띄울 토스트. 미리보기용(레시피 교체 실패 등) */
  initialToast?: ToastMessage;
  /**
   * true면 달력(API 39)·하루 식단(API 40)·남은 횟수(API 27)를 실제로 받는다.
   * 미리보기(app/dev)는 false라 요청을 보내지 않고 calendar·slotsByDate 값을 그린다
   */
  live?: boolean;
  /** 불러오는 중(피그마 p5-식단표-스켈레톤). 달력만 그리고 시트는 회색 줄 하나, 누를 수 없다 */
  isSkeleton?: boolean;
  /** 달력(API 39)을 받지 못했을 때. 달력만 그리고 시트에 문구 + 다시 시도. 다시 시도 말고는 누를 수 없다 */
  loadError?: { message: string; onRetry: () => void; isRetrying: boolean };
};

/**
 * 식단표 본문의 상태와 동작: 고른 달·날짜와 그 식단 조회, 칸 삭제·교체(API 41·42), 식단표 추가 시트·횟수 소진 스낵바,
 * 하루 식단 시트 높이 재기, 달력·하루 식단 이벤트(E56·E57·meal_slot_opened).
 */
export function useMealPlanBody({
  calendar,
  slotsByDate = {},
  hasMealPlans = true,
  remainingPlans,
  today: todayProp,
  initialDate,
  initialSheet = null,
  initialSlotMenuId,
  initialQuotaSnackbar = false,
  initialToast,
  live = false,
  isSkeleton = false,
  loadError,
}: MealPlanBodyOptions) {
  const router = useRouter();
  const [today] = useState(() => todayProp ?? todayInKst());
  const [month, setMonth] = useState(calendar.month);
  const [selectedDate, setSelectedDate] = useState(initialDate ?? today);
  const [sheet, setSheet] = useState<MealPlanSheet | null>(initialSheet);
  const [slots, setSlots] = useState(slotsByDate);
  const [menuSlotId, setMenuSlotId] = useState<number | null>(initialSlotMenuId ?? null);
  const toast = useTimedToast<ToastMessage>(initialToast ?? null);
  const quotaSnackbar = useTimedToast<true>(initialQuotaSnackbar || null, SNACKBAR_VISIBLE_MS);
  // 받기 전에는 0회로 보이되(추가 시트·빈 화면 버튼은 꺼 둠) 소진 안내·스낵바는 값이 온 뒤에만 보인다
  const remaining = remainingPlans ?? 0;
  const isQuotaExhausted = remainingPlans === 0;
  const deleteSlot = useDeleteMealSlotMutation();
  const replaceSlot = useReplaceMealSlotMutation();
  // 칸 삭제·교체는 한 번에 하나만 보낸다(blueprint §5 중복 제출, #444). 시트가 닫힌 뒤 요청이 시작돼 ref로도 막는다
  const slotRequestLock = useRef(false);
  const pendingSlot: { slotId: number; action: SlotAction } | null = deleteSlot.isPending
    ? { slotId: deleteSlot.variables, action: "DELETE" }
    : replaceSlot.isPending
      ? { slotId: replaceSlot.variables, action: "REPLACE" }
      : null;
  const isSlotBusy = pendingSlot !== null;

  // 실제 화면: 고른 달·고른 날을 그때그때 받는다. 처음 달은 useLiveMealPlan이 받아 둔 캐시를 쓴다
  const monthQuery = useMealPlanCalendarQuery(month, live);
  const dayQuery = useMealPlanDayQuery(selectedDate, live);
  const monthView = live ? monthQuery.data : month === calendar.month ? calendar : undefined;
  const isDayLoading = isSkeleton || (live && dayQuery.isPending);
  // 값이 오기 전(불러오는 중·실패)에는 달력과 시트 제목 줄(+)을 누를 수 없게 둔다
  const isPlaceholder = isSkeleton || loadError !== undefined;
  const isDayError = live && dayQuery.isError;

  const daySlots: MealSlot[] = live
    ? (dayQuery.data?.slots.map(toMealSlot) ?? [])
    : (slots[selectedDate] ?? []);
  const menuSlot = daySlots.find((slot) => slot.slotId === menuSlotId) ?? null;

  // E56: 달마다 달력을 처음 받았을 때 한 번
  const viewedMonthsRef = useRef(new Set<string>());
  useEffect(() => {
    if (!live || !monthView || viewedMonthsRef.current.has(monthView.month)) return;
    viewedMonthsRef.current.add(monthView.month);
    track("meal_calendar_viewed", {
      month_offset: dayjs(`${monthView.month}-01`).diff(dayjs(`${today.slice(0, 7)}-01`), "month"),
      has_plan: monthView.datesWithMeals.length > 0,
    });
  }, [live, monthView, today]);

  // E57: 날짜를 고르고 그날 식단을 받았을 때 한 번
  const viewedDayRef = useRef<string | null>(null);
  const dayData = dayQuery.data;
  useEffect(() => {
    if (!live || !dayData || dayData.date !== selectedDate) return;
    if (viewedDayRef.current === selectedDate) return;
    viewedDayRef.current = selectedDate;
    track("meal_day_viewed", {
      date_relation: dateRelation(selectedDate, today),
      slot_count: dayData.slots.length,
    });
  }, [live, dayData, selectedDate, today]);
  const isPast = selectedDate < today;
  // 식단표를 한 번도 만들지 않았으면 빈 화면(피그마 p5-빈 리스트). 식단 없는 달은 달력을 그대로 보인다
  const isEmpty = !hasMealPlans;

  // 시트 높이: 메인 헤더 아래 끝(펼침)과 달력 아래 끝(접힘)을 재서 정한다. 그리기 전에 재서 시트가 미끄러져 보이지 않게 한다
  const mainRef = useRef<HTMLElement>(null);
  const calendarRef = useRef<HTMLDivElement>(null);
  const [sheetAnchor, setSheetAnchor] = useState<{ header: number; calendar: number } | null>(null);
  useLayoutEffect(() => {
    const main = mainRef.current;
    const calendarBox = calendarRef.current;
    if (!main || !calendarBox) return;
    const measure = () => {
      const mainTop = main.getBoundingClientRect().top;
      // 헤더는 맨 위에 붙어 있어(sticky) main의 문서 위치가 곧 헤더 높이다. 달력 끝은 main 기준이라 스크롤과 상관없다
      const header = Math.round(mainTop + window.scrollY);
      const calendarBottom = Math.round(
        header + calendarBox.getBoundingClientRect().bottom - mainTop,
      );
      setSheetAnchor((prev) =>
        prev?.header === header && prev.calendar === calendarBottom
          ? prev
          : { header, calendar: calendarBottom },
      );
    };
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(calendarBox);
    // 알림 띠가 늦게 오거나 사라지면 헤더 높이가 바뀐다
    if (main.previousElementSibling) observer.observe(main.previousElementSibling);
    return () => observer.disconnect();
  }, [isEmpty]);
  const sheetHeight = sheetAnchor
    ? {
        collapsed: `max(${SHEET_MIN_COLLAPSED}, calc(100dvh - ${sheetAnchor.calendar + SHEET_GAP_BELOW_CALENDAR}px))`,
        expanded: `calc(100dvh - ${sheetAnchor.header}px)`,
      }
    : SHEET_FALLBACK;

  const goSetup = () => {
    // 다른 화면으로 가기 전에 시트를 먼저 닫는다(blueprint §7.1)
    setSheet(null);
    pushForward(router, MEAL_PLAN_SETUP_PATH);
  };

  // 토스트와 스낵바는 자리가 달라 하나만 보이게 한다
  const showToast = (message: ToastMessage) => {
    quotaSnackbar.dismiss();
    toast.show(message);
  };

  // 시트의 +: 이번 달 횟수를 다 썼으면 추가 시트 대신 스낵바(피그마 6313:4528), 아니면 식단표 추가 시트
  const handleAdd = () => {
    if (isQuotaExhausted) {
      toast.dismiss();
      quotaSnackbar.show(true);
    } else {
      setSheet("add");
    }
  };

  const handleMore = (slotId: number) => {
    if (isSlotBusy) return;
    setMenuSlotId(slotId);
  };

  const showSlotError = (error: unknown, message = getErrorMessage(error)) => {
    trackErrorShown(error);
    showToast({ variant: "error", message });
  };

  const handleSlotAction = (action: SlotAction) => {
    const slotId = menuSlotId;
    setMenuSlotId(null);
    if (slotId === null) return;
    if (!live) {
      // 미리보기: 서버 없이 목록에서만 지운다(교체는 보여 줄 값이 없어 그대로 둔다)
      if (action === "DELETE") {
        setSlots((prev) => ({
          ...prev,
          [selectedDate]: (prev[selectedDate] ?? []).filter((slot) => slot.slotId !== slotId),
        }));
      }
      return;
    }
    if (slotRequestLock.current) return;
    slotRequestLock.current = true;
    const release = () => {
      slotRequestLock.current = false;
    };
    // 이벤트 E79·E80·E81(meal_slot_deleted·replaced·replace_failed)은 서버가 보낸다
    if (action === "DELETE") {
      deleteSlot.mutate(slotId, { onError: (error) => showSlotError(error), onSettled: release });
      return;
    }
    // 교체: AI가 새 레시피를 만드는 동안 그 줄에 스피너. 실패는 차감 없이 기존 칸을 둔다.
    // 재료 부족·레시피 횟수 소진만 이유를 알리고, 그 외는 공통 실패 토스트.
    replaceSlot.mutate(slotId, {
      onSuccess: (data) => {
        // 새 레시피의 부족한 재료를 담았을 때만(레시피 저장과 같은 문구, domain-rules 5)
        if (data.cartAddedCount > 0) {
          showToast({
            variant: "success",
            message: `부족한 재료 ${data.cartAddedCount}개를 장바구니에 담았어요`,
          });
        }
      },
      onError: (error) => showSlotError(error, replaceFailureMessage(error)),
      onSettled: release,
    });
  };

  // 지난 날은 보기만 한다. ⋮를 그리지 않는다(domain-rules 5)
  const slotMoreHandler = (slotId: number) => (isPast ? undefined : () => handleMore(slotId));

  const slotOpenHandler = (slot: MealSlot) =>
    live
      ? () =>
          track("meal_slot_opened", {
            meal_type: slot.mealType.toLowerCase() as "breakfast" | "lunch" | "dinner",
            date_relation: dateRelation(selectedDate, today),
          })
      : undefined;

  const selectMonth = (next: string) => {
    setMonth(next);
    // 이번 달로 돌아오면 처음 화면처럼 오늘, 다른 달이면 1일을 고른다(#217 리뷰)
    setSelectedDate(next === today.slice(0, 7) ? today : `${next}-01`);
    setSheet(null);
  };

  const goSubscription = () => {
    quotaSnackbar.dismiss();
    pushForward(router, SUBSCRIPTION_HREF);
  };

  return {
    today,
    month,
    monthView,
    selectedDate,
    selectDate: setSelectedDate,
    selectMonth,
    sheet,
    openSheet: setSheet,
    closeSheet: () => setSheet(null),
    remaining,
    isQuotaExhausted,
    isEmpty,
    isPlaceholder,
    isDayLoading,
    /** 하루 식단을 받지 못함. 없으면 null */
    dayError: isDayError
      ? {
          message: getErrorMessage(dayQuery.error),
          retry: () => void dayQuery.refetch(),
          isRetrying: dayQuery.isFetching,
        }
      : null,
    daySlots,
    pendingSlot,
    isSlotBusy,
    slotMoreHandler,
    slotOpenHandler,
    menuSlot,
    closeSlotMenu: () => setMenuSlotId(null),
    handleSlotAction,
    handleAdd,
    goSetup,
    mainRef,
    calendarRef,
    sheetAnchor,
    sheetHeight,
    toast,
    quotaSnackbar,
    goSubscription,
  };
}
