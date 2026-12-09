"use client";

import { useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import Image from "next/image";
import { useRouter } from "next/navigation";

import { AddIcon, AltArrowDownIcon } from "@solar-icons/react/linear";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { BottomSheet } from "@/components/BottomSheet/BottomSheet";
import { Button } from "@/components/Button/Button";
import { DraggableSheet } from "@/components/DraggableSheet/DraggableSheet";
import { EmptyState } from "@/components/EmptyState/EmptyState";
import { IconButton } from "@/components/IconButton/IconButton";
import { InputSheet } from "@/components/InputSheet/InputSheet";
import { ListErrorState } from "@/components/ListErrorState/ListErrorState";
import { SelectSheet } from "@/components/SelectSheet/SelectSheet";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { Snackbar, SNACKBAR_VISIBLE_MS } from "@/components/Snackbar/Snackbar";
import { Toast } from "@/components/Toast/Toast";
import { type WheelOption, WheelPicker } from "@/components/WheelPicker/WheelPicker";
import { useIsClient } from "@/hooks/useIsClient";
import { useTimedToast } from "@/hooks/useTimedToast";
import { isApiError } from "@/lib/api/errors";
import { dayjs, todayInKst } from "@/lib/dayjs";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { pushForward } from "@/lib/nav-transition";
import { SUBSCRIPTION_HREF } from "@/lib/navigation";
import {
  useDeleteMealSlotMutation,
  useMealPlanCalendarQueries,
  useMealPlanCalendarQuery,
  useMealPlanDayQuery,
  useReplaceMealSlotMutation,
} from "@/lib/queries/meal-plans";
import { useProfileQuery } from "@/lib/queries/profile";
import { useUsageQuotasQuery } from "@/lib/queries/usage-quotas";

import { TabScreenHeader } from "../../../../_components/TabScreenHeader/TabScreenHeader";
import { MealPlanQuotaNotice } from "../../../_components/MealPlanQuotaNotice/MealPlanQuotaNotice";
import { MEAL_PLAN_FAIL_NOTICE, MEAL_PLAN_SETUP_PATH } from "../../../_lib/meal-plan";
import {
  dateRelation,
  formatDayTitle,
  formatMonthTitle,
  type MealPlanCalendar,
  type MealSlot,
  toMealSlot,
} from "../../_lib/calendar";
import { readMealPlanPresence, writeMealPlanPresence } from "../../_lib/meal-plan-presence";
import { MealSlotRow } from "../MealSlotRow/MealSlotRow";
import { MonthCalendar } from "../MonthCalendar/MonthCalendar";

import styles from "./MealPlanContainer.module.css";

const CALENDAR_PATH = "/user/meal-plan/calendar";

/**
 * 완료 알림(?mealPlanId=)으로 들어올 때 식단표를 찾는 달 범위(오늘 달 기준).
 * 알림은 30일 보관·식단은 최대 7일이라 지난달~다다음달이면 대부분 찾고,
 * 그 밖(더 먼 과거·미래)은 시작일 대신 오늘을 연다. API 44에 시작일이 오면 그쪽으로 바꿀 수 있다
 */
const FOCUS_MONTH_OFFSETS = [-1, 0, 1, 2] as const;

type SlotAction = "DELETE" | "REPLACE";
const SLOT_ACTIONS = [
  { value: "DELETE", label: "식단 삭제" },
  { value: "REPLACE", label: "레시피 교체" },
] as const satisfies readonly { value: SlotAction; label: string }[];

type MealPlanSheet = "month" | "add";

type ToastMessage = { variant: "success" | "error"; message: string };

/** 레시피 교체(API 42)가 실패했을 때. 기존 칸은 그대로 남고 횟수도 차감하지 않는다 */
const REPLACE_FAIL_MESSAGE = "레시피 교체에 실패했어요";
const REPLACE_NO_INGREDIENTS_MESSAGE = "재료가 부족해 레시피 변경에 실패했어요";

function replaceFailureMessage(error: unknown): string {
  if (!isApiError(error)) return REPLACE_FAIL_MESSAGE;
  if (error.code === "MEAL_PLAN_NO_INGREDIENTS") return REPLACE_NO_INGREDIENTS_MESSAGE;
  if (error.code === "GENERATION_LIMIT_EXCEEDED") return getErrorMessage(error);
  return REPLACE_FAIL_MESSAGE;
}
/** 피그마 p5-식단표-식단표 횟수 모두 소진(6313:4528): 시트 제목 아래 안내와 + 를 눌렀을 때 스낵바 */
const QUOTA_EXHAUSTED_NOTICE = "이번 달 식단표 생성 횟수를 전부 사용했어요";
const QUOTA_EXHAUSTED_SNACKBAR = "식단표 생성 횟수를 모두 소진했어요";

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

type MealPlanContainerProps = {
  /** 달력 값(API 39). 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  calendar?: MealPlanCalendar;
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
  /** 프리미엄 구독 중이면(API 5 plan) 횟수 소진 스낵바의 버튼이 "구독하기" 대신 "확인"(닫기) */
  isPremium?: boolean;
  /** 가장 급한 알림 한 줄(API 43). 없으면 알림 띠를 그리지 않는다 */
  notice?: { message: string; unreadCount: number };
  /** 오늘("2026-11-17"). 미리보기용, 기본은 화면을 연 날 */
  today?: string;
  /** 처음 고른 날짜. 미리보기용, 기본은 오늘 */
  initialDate?: string;
  /** 처음부터 열어 둘 시트. 미리보기용 */
  initialSheet?: MealPlanSheet | null;
  /** 처음부터 ⋮ 시트를 열 식단 id. 미리보기용(p5-식단표-케밥 클릭) */
  initialSlotMenuId?: number;
  /** 하루 식단 시트를 펼친 채로 시작. 미리보기용(p5-식단표-바텀 시트 높이 조절) */
  initialExpanded?: boolean;
  /** 처음부터 횟수 소진 스낵바를 띄운다. 미리보기용(p5-식단표-식단표 횟수 모두 소진) */
  initialQuotaSnackbar?: boolean;
  /** 처음부터 띄울 토스트. 미리보기용(레시피 교체 실패 등) */
  initialToast?: ToastMessage;
  /**
   * 불러오는 중을 기기 기록과 상관없이 달력 스켈레톤(p5-식단표-스켈레톤)으로 그린다. 미리보기용.
   * 실제 화면(페이지 fallback·불러오는 중)은 이 기기에서 마지막으로 본 식단표 유무를 따른다(meal-plan-presence)
   */
  calendarSkeleton?: boolean;
  /**
   * true면 달력(API 39)·하루 식단(API 40)·남은 횟수(API 27)를 실제로 받는다.
   * 미리보기(app/dev)는 false라 요청을 보내지 않고 calendar·slotsByDate 값을 그린다
   */
  live?: boolean;
  /**
   * 완료 알림에서 들어온 식단표 id(주소 ?mealPlanId=). 그 식단표의 시작일을 골라서 연다.
   * 지난달~다다음달 달력에서 찾고, 못 찾으면 오늘을 고른다. live일 때만 쓴다
   */
  focusMealPlanId?: number | null;
};

/**
 * p5 식단표. 달력(식단 있는 날 띠) + 고른 날의 식단 드래그 시트. 식단표를 한 번도 만들지 않았으면 빈 화면(식단표 만들기).
 * 식단이 없는 달·날도 달력과 "이 날은 식단이 없어요"로 보인다. 지난 달·지난 날도 볼 수 있다(domain-rules 5).
 * "2026년 11월 ∨"는 월 선택 휠, 시트의 +는 식단표 추가 시트, ⋮는 식단 삭제(API 41)·레시피 교체(API 42)(domain-rules 5, #177).
 * 이번 달 횟수를 다 쓰면 +는 꺼진 색·제목 아래 안내, 누르면 스낵바(피그마 6313:4528, #326). 지난 날은 ⋮가 없다.
 * 상태: 불러오는 중 / 불러오기 실패 / 식단표 / 시트 펼침 / ⋮ 시트 / 지우거나 바꾸는 중 / 월 선택 / 식단표 추가 / 식단 없는 날 / 빈 화면 /
 * 횟수 소진(스낵바) / 교체 실패 토스트.
 */
export function MealPlanContainer({
  calendar,
  notice,
  live = false,
  focusMealPlanId = null,
  calendarSkeleton = false,
  ...rest
}: MealPlanContainerProps) {
  return (
    <>
      <TabScreenHeader activeHref={CALENDAR_PATH} notice={notice} />
      {live ? (
        <LiveMealPlan focusMealPlanId={focusMealPlanId} {...rest} />
      ) : calendar ? (
        <MealPlanBody calendar={calendar} {...rest} />
      ) : (
        <MealPlanSkeleton followDeviceHint={!calendarSkeleton} />
      )}
    </>
  );
}

/**
 * 불러오는 중(피그마 p5-식단표-스켈레톤): 이번 달 달력은 그대로(식단 띠 없이), 하루 식단 시트에는 회색 줄 하나.
 * 오늘 날짜가 필요해서 브라우저에서만 그린다. 미리 그리는 화면(cacheComponents)에서는 시계를 읽지 않고 빈 자리만 둔다.
 * followDeviceHint면 이 기기에서 식단표가 있다고 본 적이 있을 때만 달력 스켈레톤이고, 아니면(없음·기록 없음) 빈 자리다.
 * 식단표가 없는 사람에게 달력이 잠깐 보였다가 빈 화면으로 바뀌지 않게 하려는 것이다(meal-plan-presence)
 */
function MealPlanSkeleton({ followDeviceHint = true }: { followDeviceHint?: boolean }) {
  const isClient = useIsClient();
  if (!isClient) return <MealPlanLoadingShell />;
  if (followDeviceHint && readMealPlanPresence() !== true) return <MealPlanLoadingShell />;
  return <MealPlanCalendarSkeleton />;
}

function MealPlanCalendarSkeleton() {
  const [today] = useState(() => todayInKst());
  return (
    <MealPlanBody
      calendar={{ month: today.slice(0, 7), periods: [], datesWithMeals: [] }}
      today={today}
      isSkeleton
    />
  );
}

/**
 * 식단표가 있는지 모를 때(서버에서 미리 그리는 화면, 이 기기 기록 없음)의 자리. 달력·빈 화면 어느 쪽으로도 보이지 않게
 * 바탕만 둔다. 바탕(bg/section)은 달력 화면과 같고 빈 화면 그라데이션의 시작 색과도 거의 같아 바뀔 때 튀지 않는다
 */
function MealPlanLoadingShell() {
  return <main className={styles.main} aria-busy="true" />;
}

/**
 * 실제 화면: 이번 달 달력(API 39)과 남은 횟수(API 27)를 받고, 처음 고를 날짜를 정한 뒤 본문을 그린다.
 * 완료 알림에서 왔으면(focusMealPlanId) 지난달~다다음달 달력에서 그 식단표의 시작일을 고른다.
 * 오늘은 서버와 같은 KST 날짜로 센다.
 */
function LiveMealPlan({
  focusMealPlanId,
  ...rest
}: Omit<MealPlanContainerProps, "notice" | "calendar" | "live">) {
  const [today] = useState(() => todayInKst());
  const currentMonth = today.slice(0, 7);
  const focus = focusMealPlanId ?? null;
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
    return (
      <MealPlanBody
        calendar={{ month: currentMonth, periods: [], datesWithMeals: [] }}
        today={today}
        loadError={{
          message: getErrorMessage(current.error),
          onRetry: () => void current.refetch(),
          isRetrying: current.isFetching,
        }}
      />
    );
  }
  // 식단표를 한 번도 만들지 않았으면 빈 화면(피그마 p5-빈 리스트). 응답 전이라도 이 기기에서 마지막으로 본 값이 "없음"이면
  // 빈 화면을 먼저 그린다(알림 진입은 식단표가 있으니 제외). 응답 전후 모두 같은 자리의 같은 컴포넌트라 응답이 와도 다시 그리지 않아
  // 그림이 올라오는 움직임도 한 번만 보인다. 한 번이라도 받지 못했으면(다시 시도 중) 미리 그리지 않는다. 다시 받는 동안
  // 상태가 pending으로 돌아가 에러 화면 → 빈 화면 → 에러 화면으로 오가지 않게 한다(PR #705 리뷰)
  const isEmpty = current.data
    ? !current.data.hasAnyMealPlan
    : focus === null && presenceHint === false && current.errorUpdateCount === 0;
  if (isEmpty) {
    return (
      <MealPlanEmpty
        remaining={quota.data?.mealPlan.remaining}
        onCreate={() => router.push(MEAL_PLAN_SETUP_PATH)}
      />
    );
  }
  // 알림 진입은 찾는 달이 모두 올 때까지 기다린다(못 찾으면 오늘로 연다)
  if (!current.data || (focus !== null && calendars.some((query) => query.isPending))) {
    return <MealPlanSkeleton />;
  }

  const calendar = focusedCalendar ?? current.data;
  const initialDate = focused?.startDate ?? today;
  return (
    <MealPlanBody
      key={`${calendar.month}-${initialDate}`}
      {...rest}
      calendar={calendar}
      remainingPlans={quota.data?.mealPlan.remaining}
      isPremium={profile.data?.plan === "PREMIUM"}
      today={today}
      initialDate={initialDate}
      live
    />
  );
}

/**
 * 식단표를 한 번도 만들지 않았을 때(피그마 p5-빈 리스트 5782-4702): 문구, 그 아래 식단표 그림, 아래 "식단표 만들기".
 * 화면에 들어오면 그림이 아래에서 위로 스르륵 올라온다. 그림을 다 받은 뒤에 움직여서 느린 네트워크에서도 올라오는 모습이 보인다.
 * 남은 횟수(API 27)를 받기 전에는 숫자를 비워 두고 버튼은 켜 둔다. 0회가 확인됐을 때만 끈다(PR #705 리뷰).
 * 횟수가 없는데 받기 전에 눌렀으면 생성 화면이 다시 확인한다
 */
function MealPlanEmpty({
  remaining,
  onCreate,
}: {
  remaining: number | undefined;
  onCreate: () => void;
}) {
  const [isImageLoaded, setIsImageLoaded] = useState(false);
  return (
    <>
      <main className={styles.emptyMain}>
        <div className={styles.empty}>
          <div className={styles.emptyText}>
            <p className={styles.emptyLabel}>이번 주 식단표가 아직 없어요</p>
            <p className={styles.emptyTitle}>
              냉장고 재료를 활용해서
              <br />
              식단을 만들어 드려요
            </p>
          </div>
          {/* 피그마 image 59(6583:6345): 채소·고기와 달력 꾸밈 그림. 뜻은 위 문구가 전한다 */}
          <Image
            src="/images/meal-plan/empty-calendar.webp"
            alt=""
            width={235}
            height={235}
            loading="eager"
            className={styles.emptyImage}
            data-loaded={isImageLoaded || undefined}
            onLoad={() => setIsImageLoaded(true)}
          />
        </div>
      </main>
      <BottomBar
        topNotice={<MealPlanQuotaNotice remaining={remaining} />}
        bottomNotice={MEAL_PLAN_FAIL_NOTICE}
      >
        <Button disabled={remaining === 0} onClick={onCreate}>
          식단표 만들기
        </Button>
      </BottomBar>
    </>
  );
}

/** 값이 온 뒤의 화면. 오늘 날짜는 이때 읽는다(미리 그리는 빈 화면에서는 시각을 읽지 않음, cacheComponents) */
function MealPlanBody({
  calendar,
  slotsByDate = {},
  hasMealPlans = true,
  remainingPlans,
  isPremium = false,
  today: todayProp,
  initialDate,
  initialSheet = null,
  initialSlotMenuId,
  initialExpanded = false,
  initialQuotaSnackbar = false,
  initialToast,
  live = false,
  isSkeleton = false,
  loadError,
}: Omit<MealPlanContainerProps, "notice" | "focusMealPlanId"> & {
  calendar: MealPlanCalendar;
  /** 불러오는 중(피그마 p5-식단표-스켈레톤). 달력만 그리고 시트는 회색 줄 하나, 누를 수 없다 */
  isSkeleton?: boolean;
  /** 달력(API 39)을 받지 못했을 때. 달력만 그리고 시트에 문구 + 다시 시도. 다시 시도 말고는 누를 수 없다 */
  loadError?: { message: string; onRetry: () => void; isRetrying: boolean };
}) {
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

  // 실제 화면: 고른 달·고른 날을 그때그때 받는다. 처음 달은 LiveMealPlan이 받아 둔 캐시를 쓴다
  const monthQuery = useMealPlanCalendarQuery(month, { enabled: live });
  const dayQuery = useMealPlanDayQuery(selectedDate, { enabled: live });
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

  const quotaNotice = <MealPlanQuotaNotice remaining={remaining} />;

  if (isEmpty) {
    return <MealPlanEmpty remaining={remaining} onCreate={goSetup} />;
  }

  return (
    <>
      <main
        ref={mainRef}
        className={styles.main}
        // 화면이 낮아 접힌 시트가 달력을 덮으면 그만큼 스크롤해서 달력 끝을 볼 수 있게 한다
        style={{ paddingBottom: sheetHeight.collapsed }}
        aria-busy={isSkeleton || undefined}
        inert={isPlaceholder}
      >
        <div className={styles.monthRow}>
          <button
            type="button"
            className={styles.monthButton}
            aria-haspopup="dialog"
            onClick={() => setSheet("month")}
          >
            {formatMonthTitle(month)}
            <AltArrowDownIcon className={styles.monthArrow} aria-hidden="true" />
          </button>
        </div>
        <div ref={calendarRef}>
          <MonthCalendar
            month={month}
            // 다른 달로 바꾸면 그 달 달력(API 39 ?month=)을 받는 동안 띠 없이 보인다
            periods={monthView?.periods ?? []}
            datesWithMeals={monthView?.datesWithMeals ?? []}
            today={today}
            selectedDate={selectedDate}
            onSelectDate={setSelectedDate}
          />
        </div>
      </main>

      {/* 높이를 잰 뒤에 그린다(잰 값으로 처음부터 그려 미끄러지는 움직임 없이). 재는 것은 그리기 전이라 빈 순간이 보이지 않는다 */}
      {sheetAnchor && (
        <DraggableSheet
          collapsedHeight={sheetHeight.collapsed}
          expandedHeight={sheetHeight.expanded}
          label={formatDayTitle(selectedDate)}
          defaultExpanded={initialExpanded}
        >
          <div className={styles.day}>
            <div className={styles.dayHead} inert={isPlaceholder}>
              <div className={styles.dayTitleRow}>
                <h2 className={styles.dayTitle}>{formatDayTitle(selectedDate)}</h2>
                {/* 횟수 소진이면 꺼진 색(icon/disabled)이지만 누를 수 있다. 누르면 스낵바로 이유를 알린다 */}
                <IconButton
                  icon={<AddIcon strokeWidth={1.8} />}
                  iconSize={24}
                  label="식단표 추가"
                  onClick={handleAdd}
                  aria-disabled={isQuotaExhausted || undefined}
                  className={styles.add}
                />
              </div>
              {isQuotaExhausted && (
                <p className={styles.quotaExhausted}>{QUOTA_EXHAUSTED_NOTICE}</p>
              )}
            </div>
            {loadError ? (
              <ListErrorState
                message={loadError.message}
                onRetry={loadError.onRetry}
                isRetrying={loadError.isRetrying}
              />
            ) : isDayLoading ? (
              // 피그마 p5-식단표-스켈레톤: 제목 아래 회색 줄 하나(44)
              <div className={styles.slots} aria-busy="true">
                <Skeleton width="100%" height="2.75rem" />
              </div>
            ) : isDayError ? (
              <ListErrorState
                message={getErrorMessage(dayQuery.error)}
                onRetry={() => void dayQuery.refetch()}
                isRetrying={dayQuery.isFetching}
              />
            ) : daySlots.length === 0 ? (
              // 피그마 p5-식단표-바텀 시트-빈 리스트
              <EmptyState>이 날은 식단이 없어요</EmptyState>
            ) : (
              // 날짜를 바꾸면 그날 식단(API 40 /user/meal-plans/days/{date})을 받는다
              <ul className={styles.slots}>
                {daySlots.map((slot) => (
                  <li key={slot.slotId}>
                    <MealSlotRow
                      slot={slot}
                      // 지난 날은 보기만 한다. ⋮를 그리지 않는다(domain-rules 5)
                      onMore={isPast ? undefined : () => handleMore(slot.slotId)}
                      pendingAction={
                        pendingSlot?.slotId === slot.slotId ? pendingSlot.action : null
                      }
                      isMoreDisabled={isSlotBusy}
                      onOpen={
                        live
                          ? () =>
                              track("meal_slot_opened", {
                                meal_type: slot.mealType.toLowerCase() as
                                  "breakfast" | "lunch" | "dinner",
                                date_relation: dateRelation(selectedDate, today),
                              })
                          : undefined
                      }
                    />
                  </li>
                ))}
              </ul>
            )}
          </div>
        </DraggableSheet>
      )}

      {sheet === "month" && (
        <MonthPickerSheet
          month={month}
          onClose={() => setSheet(null)}
          onConfirm={(next) => {
            setMonth(next);
            // 이번 달로 돌아오면 처음 화면처럼 오늘, 다른 달이면 1일을 고른다(#217 리뷰)
            setSelectedDate(next === today.slice(0, 7) ? today : `${next}-01`);
            setSheet(null);
          }}
        />
      )}

      {/* 피그마 p5-식단표-식단표 추가: 제목·닫기 없는 시트. 남은 횟수 + 식단표 만들기 + 안내 */}
      <BottomSheet
        isOpen={sheet === "add"}
        onClose={() => setSheet(null)}
        title="식단표 추가"
        isHeaderHidden
        isSquare
        footer={
          <div className={styles.addFooter}>
            <p className={styles.addNotice}>{quotaNotice}</p>
            <Button disabled={remaining === 0} onClick={goSetup}>
              식단표 만들기
            </Button>
            <p className={styles.addFail}>{MEAL_PLAN_FAIL_NOTICE}</p>
          </div>
        }
      >
        {null}
      </BottomSheet>

      <SelectSheet
        isOpen={menuSlot !== null}
        onClose={() => setMenuSlotId(null)}
        title={menuSlot?.title ?? ""}
        options={SLOT_ACTIONS}
        defaultValues={[]}
        notice="레시피를 교체하면 레시피 사용 횟수를 1회 차감해요"
        onConfirm={([action]) => handleSlotAction(action)}
      />

      {/* 문구를 바꿔 끼우면 읽히도록 항상 그려 두는 영역(blueprint §6.3) */}
      {/* 접힌 시트 위 16에 띄운다 */}
      <div
        className={styles.toastArea}
        style={{ bottom: `calc(${sheetHeight.collapsed} + var(--space-16))` }}
        role="status"
        aria-live="polite"
      >
        {toast.value && (
          <Toast variant={toast.value.variant} isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value.message}
          </Toast>
        )}
      </div>

      {/* 횟수 소진 스낵바: 피그마처럼 화면 아래(시트 위에 겹쳐) 18. 5초 보인다 */}
      <div className={styles.snackbarArea} role="status" aria-live="polite">
        {quotaSnackbar.value && (
          <Snackbar
            isLeaving={quotaSnackbar.isLeaving}
            onLeft={quotaSnackbar.remove}
            // 프리미엄은 더 올릴 구독이 없어 "확인"(닫기), 기본 회원은 "구독하기"(구독 화면)
            action={
              isPremium
                ? { label: "확인", onClick: quotaSnackbar.dismiss }
                : {
                    label: "구독하기",
                    onClick: () => {
                      quotaSnackbar.dismiss();
                      pushForward(router, SUBSCRIPTION_HREF);
                    },
                  }
            }
          >
            {QUOTA_EXHAUSTED_SNACKBAR}
          </Snackbar>
        )}
      </div>
    </>
  );
}

/** 2자리 연도·월 휠 값 */
function range(from: number, to: number, label: (n: number) => string): WheelOption[] {
  return Array.from({ length: to - from + 1 }, (_, i) => ({
    value: String(from + i),
    label: label(from + i),
  }));
}

/**
 * 피그마 p5-식단표-날짜 수정: "캘린더 선택" 입력 시트, 연·월 휠 2열(26 / 11), "수정".
 * 지난 달·지난 해도 고를 수 있다(지난 식단 보기, domain-rules 5). 오늘 이전을 막는 건 식단표 생성의 시작일 휠뿐이다
 */
function MonthPickerSheet({
  month,
  onClose,
  onConfirm,
}: {
  month: string;
  onClose: () => void;
  onConfirm: (month: string) => void;
}) {
  const [year, setYear] = useState(month.slice(0, 4));
  const [monthNumber, setMonthNumber] = useState(String(Number(month.slice(5, 7))));
  const baseYear = Number(month.slice(0, 4));

  return (
    <InputSheet
      isOpen
      onClose={onClose}
      title="캘린더 선택"
      footer={
        <Button size="md" onClick={() => onConfirm(`${year}-${monthNumber.padStart(2, "0")}`)}>
          수정
        </Button>
      }
    >
      <WheelPicker
        columns={[
          {
            label: "연도",
            options: range(baseYear - 1, baseYear + 1, (n) => String(n).slice(-2)),
            value: year,
            onChange: setYear,
          },
          {
            label: "월",
            options: range(1, 12, String),
            value: monthNumber,
            onChange: setMonthNumber,
          },
        ]}
      />
    </InputSheet>
  );
}
