"use client";

import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";

import { AddIcon, AltArrowDownIcon } from "@solar-icons/react/linear";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { BottomSheet } from "@/components/BottomSheet/BottomSheet";
import { Button } from "@/components/Button/Button";
import { DraggableSheet } from "@/components/DraggableSheet/DraggableSheet";
import { EmptyState } from "@/components/EmptyState/EmptyState";
import { IconButton } from "@/components/IconButton/IconButton";
import { InputSheet } from "@/components/InputSheet/InputSheet";
import { MainHeader } from "@/components/MainHeader/MainHeader";
import { ResultState } from "@/components/ResultState/ResultState";
import { SelectSheet } from "@/components/SelectSheet/SelectSheet";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { TextButton } from "@/components/TextButton/TextButton";
import { Toast } from "@/components/Toast/Toast";
import { type WheelOption, WheelPicker } from "@/components/WheelPicker/WheelPicker";
import { useTimedToast } from "@/hooks/useTimedToast";
import { dayjs, todayInKst } from "@/lib/dayjs";
import { getErrorMessage, getErrorMessageByCode } from "@/lib/error-messages";
import { track } from "@/lib/events";
import { MAIN_TABS, NOTIFICATIONS_HREF, SETTINGS_HREF } from "@/lib/navigation";
import {
  useMealPlanCalendarQueries,
  useMealPlanCalendarQuery,
  useMealPlanDayQuery,
} from "@/lib/queries/meal-plans";
import { useNoticeBarQuery } from "@/lib/queries/notifications";
import { useUsageQuotasQuery } from "@/lib/queries/usage-quotas";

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
  /** 이번 달에 남은 식단표 생성 횟수(API 27) */
  remainingPlans?: number;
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
 * "2026년 11월 ∨"는 월 선택 휠, 시트의 +는 식단표 추가 시트, ⋮는 식단 삭제·레시피 교체(domain-rules 5).
 * 실제 화면(live)은 ⋮를 아직 그리지 않는다: 식단 삭제(API 41)·레시피 교체(API 42) 연동은 #177이라, 그 전까지는
 * 화면에서만 지워지는 가짜 동작이 보이지 않게 한다.
 * 상태: 불러오는 중 / 불러오기 실패 / 식단표 / 시트 펼침 / ⋮ 시트 / 월 선택 / 식단표 추가 / 식단 없는 날 / 빈 화면.
 */
export function MealPlanContainer({
  calendar,
  notice,
  live = false,
  focusMealPlanId = null,
  ...rest
}: MealPlanContainerProps) {
  const noticeBar = useNoticeBarQuery({ enabled: notice === undefined });
  const bannerNotice = notice ?? noticeBar.notice;
  return (
    <>
      <MainHeader
        tabs={MAIN_TABS}
        activeHref={CALENDAR_PATH}
        settingsHref={SETTINGS_HREF}
        notice={bannerNotice && { ...bannerNotice, href: NOTIFICATIONS_HREF }}
        isNoticeLoading={noticeBar.isLoading}
      />
      {live ? (
        <LiveMealPlan focusMealPlanId={focusMealPlanId} {...rest} />
      ) : calendar ? (
        <MealPlanBody calendar={calendar} {...rest} />
      ) : (
        <MealPlanSkeleton />
      )}
    </>
  );
}

function MealPlanSkeleton() {
  return (
    <main className={styles.main} aria-busy="true">
      <div className={styles.monthRow}>
        <Skeleton width="6.625rem" height="1.375rem" />
      </div>
      <Skeleton width="100%" height="18.9375rem" radius="0" />
    </main>
  );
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

  if (current.isError) {
    return (
      <main className={styles.state}>
        <ResultState
          variant="error"
          title="식단표를 불러오지 못했어요"
          description={getErrorMessage(current.error)}
          action={<Button onClick={() => void current.refetch()}>다시 시도</Button>}
        />
      </main>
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
      hasMealPlans={current.data.hasAnyMealPlan}
      remainingPlans={quota.data?.mealPlan.remaining ?? 0}
      today={today}
      initialDate={initialDate}
      live
    />
  );
}

/** 값이 온 뒤의 화면. 오늘 날짜는 이때 읽는다(미리 그리는 빈 화면에서는 시각을 읽지 않음, cacheComponents) */
function MealPlanBody({
  calendar,
  slotsByDate = {},
  hasMealPlans = true,
  remainingPlans = 0,
  today: todayProp,
  initialDate,
  initialSheet = null,
  initialSlotMenuId,
  initialExpanded = false,
  live = false,
}: Omit<MealPlanContainerProps, "notice" | "focusMealPlanId"> & { calendar: MealPlanCalendar }) {
  const router = useRouter();
  const [today] = useState(() => todayProp ?? todayInKst());
  const [month, setMonth] = useState(calendar.month);
  const [selectedDate, setSelectedDate] = useState(initialDate ?? today);
  const [sheet, setSheet] = useState<MealPlanSheet | null>(initialSheet);
  const [slots, setSlots] = useState(slotsByDate);
  const [menuSlotId, setMenuSlotId] = useState<number | null>(initialSlotMenuId ?? null);
  const toast = useTimedToast<string>();

  // 실제 화면: 고른 달·고른 날을 그때그때 받는다. 처음 달은 LiveMealPlan이 받아 둔 캐시를 쓴다
  const monthQuery = useMealPlanCalendarQuery(month, { enabled: live });
  const dayQuery = useMealPlanDayQuery(selectedDate, { enabled: live });
  const monthView = live ? monthQuery.data : month === calendar.month ? calendar : undefined;
  const isDayLoading = live && dayQuery.isPending;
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

  const goSetup = () => {
    // 다른 화면으로 가기 전에 시트를 먼저 닫는다(blueprint §7.1)
    setSheet(null);
    router.push(MEAL_PLAN_SETUP_PATH);
  };

  const handleMore = (slotId: number) => {
    // 지난 날은 보기만 한다. ⋮는 남기고 누르면 토스트(domain-rules 5)
    if (isPast) toast.show(getErrorMessageByCode("PAST_DATE_NOT_ALLOWED"));
    else setMenuSlotId(slotId);
  };

  const handleSlotAction = (action: SlotAction) => {
    const slotId = menuSlotId;
    setMenuSlotId(null);
    if (action === "DELETE") {
      // TODO: API 41(DELETE /user/meal-plan-slots/{slotId}) 뒤 달력·하루 식단 쿼리 무효화
      setSlots((prev) => ({
        ...prev,
        [selectedDate]: (prev[selectedDate] ?? []).filter((slot) => slot.slotId !== slotId),
      }));
    }
    // TODO: REPLACE는 API 42(레시피 교체, 하루 레시피 횟수 1회 차감). 실패·횟수 초과는 오류 토스트
  };

  const quotaNotice = <MealPlanQuotaNotice remaining={remainingPlans} />;

  if (isEmpty) {
    return (
      <>
        <main className={styles.emptyMain}>
          <div className={styles.empty}>
            <p className={styles.emptyLabel}>이번 주 식단표가 아직 없어요</p>
            <p className={styles.emptyTitle}>
              냉장고 재료를 활용해서
              <br />
              식단을 만들어 드려요
            </p>
          </div>
        </main>
        <BottomBar topNotice={quotaNotice} bottomNotice={MEAL_PLAN_FAIL_NOTICE}>
          <Button disabled={remainingPlans === 0} onClick={goSetup}>
            식단표 만들기
          </Button>
        </BottomBar>
      </>
    );
  }

  return (
    <>
      <main className={styles.main}>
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
        <MonthCalendar
          month={month}
          // 다른 달로 바꾸면 그 달 달력(API 39 ?month=)을 받는 동안 띠 없이 보인다
          periods={monthView?.periods ?? []}
          datesWithMeals={monthView?.datesWithMeals ?? []}
          today={today}
          selectedDate={selectedDate}
          onSelectDate={setSelectedDate}
        />
      </main>

      <DraggableSheet
        collapsedHeight="15.6875rem"
        expandedHeight="min(38.8125rem, calc(100dvh - 10rem))"
        label={formatDayTitle(selectedDate)}
        defaultExpanded={initialExpanded}
      >
        <div className={styles.day}>
          <div className={styles.dayTitleRow}>
            <h2 className={styles.dayTitle}>{formatDayTitle(selectedDate)}</h2>
            <IconButton
              icon={<AddIcon strokeWidth={1.8} />}
              iconSize={24}
              label="식단표 추가"
              onClick={() => setSheet("add")}
              className={styles.add}
            />
          </div>
          {isDayLoading ? (
            <div className={styles.slots} aria-busy="true">
              <Skeleton width="100%" height="3.5rem" />
              <Skeleton width="100%" height="3.5rem" />
            </div>
          ) : isDayError ? (
            <div className={styles.dayError}>
              <EmptyState>식단을 불러오지 못했어요</EmptyState>
              <TextButton tone="neutral" onClick={() => void dayQuery.refetch()}>
                다시 시도
              </TextButton>
            </div>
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
                    // 실제 화면은 삭제·교체 연동(#177) 전까지 ⋮를 그리지 않는다
                    onMore={live ? undefined : () => handleMore(slot.slotId)}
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
            <Button disabled={remainingPlans === 0} onClick={goSetup}>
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
        notice="레시피를 교체하게 될 경우 레시피 사용 횟수를 1회 차감 합니다"
        onConfirm={([action]) => handleSlotAction(action)}
      />

      {/* 문구를 바꿔 끼우면 읽히도록 항상 그려 두는 영역(blueprint §6.3) */}
      <div className={styles.toastArea} role="status" aria-live="polite">
        {toast.value && (
          <Toast variant="error" isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value}
          </Toast>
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
