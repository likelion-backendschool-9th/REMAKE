"use client";

import { useState } from "react";
import Image from "next/image";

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
import { Snackbar } from "@/components/Snackbar/Snackbar";
import { Toast } from "@/components/Toast/Toast";
import { type WheelOption, WheelPicker } from "@/components/WheelPicker/WheelPicker";
import { useIsClient } from "@/hooks/useIsClient";
import { todayInKst } from "@/lib/dayjs";

import { TabScreenHeader } from "../../../../_components/TabScreenHeader/TabScreenHeader";
import { MealPlanQuotaNotice } from "../../../_components/MealPlanQuotaNotice/MealPlanQuotaNotice";
import { MEAL_PLAN_FAIL_NOTICE } from "../../../_lib/meal-plan";
import { formatDayTitle, formatMonthTitle, type MealPlanCalendar } from "../../_lib/calendar";
import { readMealPlanPresence } from "../../_lib/meal-plan-presence";
import { MealSlotRow } from "../MealSlotRow/MealSlotRow";
import { MonthCalendar } from "../MonthCalendar/MonthCalendar";
import {
  type MealPlanBodyOptions,
  type SlotAction,
  useLiveMealPlan,
  useMealPlanBody,
} from "./hook";

import styles from "./mealPlanContainer.module.css";

const CALENDAR_PATH = "/user/meal-plan/calendar";

const SLOT_ACTIONS = [
  { value: "DELETE", label: "식단 삭제" },
  { value: "REPLACE", label: "레시피 교체" },
] as const satisfies readonly { value: SlotAction; label: string }[];

/** 피그마 p5-식단표-식단표 횟수 모두 소진(6313:4528): 시트 제목 아래 안내와 + 를 눌렀을 때 스낵바 */
const QUOTA_EXHAUSTED_NOTICE = "이번 달 식단표 생성 횟수를 전부 사용했어요";
const QUOTA_EXHAUSTED_SNACKBAR = "식단표 생성 횟수를 모두 소진했어요";

type MealPlanBodyProps = MealPlanBodyOptions & {
  /** 프리미엄 구독 중이면(API 5 plan) 횟수 소진 스낵바의 버튼이 "구독하기" 대신 "확인"(닫기) */
  isPremium?: boolean;
  /** 하루 식단 시트를 펼친 채로 시작. 미리보기용(p5-식단표-바텀 시트 높이 조절) */
  initialExpanded?: boolean;
};

type MealPlanContainerProps = Omit<MealPlanBodyProps, "calendar" | "isSkeleton" | "loadError"> & {
  /** 달력 값(API 39). 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  calendar?: MealPlanCalendar;
  /** 가장 급한 알림 한 줄(API 43). 없으면 알림 띠를 그리지 않는다 */
  notice?: { message: string; unreadCount: number };
  /**
   * 불러오는 중을 기기 기록과 상관없이 달력 스켈레톤(p5-식단표-스켈레톤)으로 그린다. 미리보기용.
   * 실제 화면(페이지 fallback·불러오는 중)은 이 기기에서 마지막으로 본 식단표 유무를 따른다(meal-plan-presence)
   */
  calendarSkeleton?: boolean;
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

/** 실제 화면: useLiveMealPlan이 고른 화면(실패·빈 화면·불러오는 중·식단표)을 그린다 */
function LiveMealPlan({
  focusMealPlanId,
  ...rest
}: Omit<MealPlanContainerProps, "notice" | "calendar" | "live" | "calendarSkeleton">) {
  const state = useLiveMealPlan(focusMealPlanId ?? null);

  switch (state.view) {
    case "error":
      return (
        <MealPlanBody calendar={state.calendar} today={state.today} loadError={state.loadError} />
      );
    case "empty":
      return <MealPlanEmpty remaining={state.remaining} onCreate={state.onCreate} />;
    case "loading":
      return <MealPlanSkeleton />;
    case "ready":
      return (
        <MealPlanBody
          key={`${state.calendar.month}-${state.initialDate}`}
          {...rest}
          calendar={state.calendar}
          remainingPlans={state.remainingPlans}
          isPremium={state.isPremium}
          today={state.today}
          initialDate={state.initialDate}
          live
        />
      );
  }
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
  isPremium = false,
  initialExpanded = false,
  ...options
}: MealPlanBodyProps) {
  const { isSkeleton = false, loadError } = options;
  // ref는 따로 꺼낸다(그리는 동안 읽는 값과 섞이지 않게, react-hooks/refs)
  const { mainRef, calendarRef, toast, quotaSnackbar, ...body } = useMealPlanBody(options);

  const quotaNotice = <MealPlanQuotaNotice remaining={body.remaining} />;

  if (body.isEmpty) {
    return <MealPlanEmpty remaining={body.remaining} onCreate={body.goSetup} />;
  }

  return (
    <>
      <main
        ref={mainRef}
        className={styles.main}
        // 화면이 낮아 접힌 시트가 달력을 덮으면 그만큼 스크롤해서 달력 끝을 볼 수 있게 한다
        style={{ paddingBottom: body.sheetHeight.collapsed }}
        aria-busy={isSkeleton || undefined}
        inert={body.isPlaceholder}
      >
        <div className={styles.monthRow}>
          <button
            type="button"
            className={styles.monthButton}
            aria-haspopup="dialog"
            onClick={() => body.openSheet("month")}
          >
            {formatMonthTitle(body.month)}
            <AltArrowDownIcon className={styles.monthArrow} aria-hidden="true" />
          </button>
        </div>
        <div ref={calendarRef}>
          <MonthCalendar
            month={body.month}
            // 다른 달로 바꾸면 그 달 달력(API 39 ?month=)을 받는 동안 띠 없이 보인다
            periods={body.monthView?.periods ?? []}
            datesWithMeals={body.monthView?.datesWithMeals ?? []}
            today={body.today}
            selectedDate={body.selectedDate}
            onSelectDate={body.selectDate}
          />
        </div>
      </main>

      {/* 높이를 잰 뒤에 그린다(잰 값으로 처음부터 그려 미끄러지는 움직임 없이). 재는 것은 그리기 전이라 빈 순간이 보이지 않는다 */}
      {body.sheetAnchor && (
        <DraggableSheet
          collapsedHeight={body.sheetHeight.collapsed}
          expandedHeight={body.sheetHeight.expanded}
          label={formatDayTitle(body.selectedDate)}
          defaultExpanded={initialExpanded}
        >
          <div className={styles.day}>
            <div className={styles.dayHead} inert={body.isPlaceholder}>
              <div className={styles.dayTitleRow}>
                <h2 className={styles.dayTitle}>{formatDayTitle(body.selectedDate)}</h2>
                {/* 횟수 소진이면 꺼진 색(icon/disabled)이지만 누를 수 있다. 누르면 스낵바로 이유를 알린다 */}
                <IconButton
                  icon={<AddIcon strokeWidth={1.8} />}
                  iconSize={24}
                  label="식단표 추가"
                  onClick={body.handleAdd}
                  aria-disabled={body.isQuotaExhausted || undefined}
                  className={styles.add}
                />
              </div>
              {body.isQuotaExhausted && (
                <p className={styles.quotaExhausted}>{QUOTA_EXHAUSTED_NOTICE}</p>
              )}
            </div>
            {loadError ? (
              <ListErrorState
                message={loadError.message}
                onRetry={loadError.onRetry}
                isRetrying={loadError.isRetrying}
              />
            ) : body.isDayLoading ? (
              // 피그마 p5-식단표-스켈레톤: 제목 아래 회색 줄 하나(44)
              <div className={styles.slots} aria-busy="true">
                <Skeleton width="100%" height="2.75rem" />
              </div>
            ) : body.dayError ? (
              <ListErrorState
                message={body.dayError.message}
                onRetry={body.dayError.retry}
                isRetrying={body.dayError.isRetrying}
              />
            ) : body.daySlots.length === 0 ? (
              // 피그마 p5-식단표-바텀 시트-빈 리스트
              <EmptyState>이 날은 식단이 없어요</EmptyState>
            ) : (
              // 날짜를 바꾸면 그날 식단(API 40 /user/meal-plans/days/{date})을 받는다
              <ul className={styles.slots}>
                {body.daySlots.map((slot) => (
                  <li key={slot.slotId}>
                    <MealSlotRow
                      slot={slot}
                      // 지난 날은 ⋮가 없다(slotMoreHandler가 undefined)
                      onMore={body.slotMoreHandler(slot.slotId)}
                      pendingAction={
                        body.pendingSlot?.slotId === slot.slotId ? body.pendingSlot.action : null
                      }
                      isMoreDisabled={body.isSlotBusy}
                      onOpen={body.slotOpenHandler(slot)}
                    />
                  </li>
                ))}
              </ul>
            )}
          </div>
        </DraggableSheet>
      )}

      {body.sheet === "month" && (
        <MonthPickerSheet
          month={body.month}
          onClose={body.closeSheet}
          onConfirm={body.selectMonth}
        />
      )}

      {/* 피그마 p5-식단표-식단표 추가: 제목·닫기 없는 시트. 남은 횟수 + 식단표 만들기 + 안내 */}
      <BottomSheet
        isOpen={body.sheet === "add"}
        onClose={body.closeSheet}
        title="식단표 추가"
        isHeaderHidden
        isSquare
        footer={
          <div className={styles.addFooter}>
            <p className={styles.addNotice}>{quotaNotice}</p>
            <Button disabled={body.remaining === 0} onClick={body.goSetup}>
              식단표 만들기
            </Button>
            <p className={styles.addFail}>{MEAL_PLAN_FAIL_NOTICE}</p>
          </div>
        }
      >
        {null}
      </BottomSheet>

      <SelectSheet
        isOpen={body.menuSlot !== null}
        onClose={body.closeSlotMenu}
        title={body.menuSlot?.title ?? ""}
        options={SLOT_ACTIONS}
        defaultValues={[]}
        notice="레시피를 교체하면 레시피 사용 횟수를 1회 차감해요"
        onConfirm={([action]) => body.handleSlotAction(action)}
      />

      {/* 문구를 바꿔 끼우면 읽히도록 항상 그려 두는 영역(blueprint §6.3) */}
      {/* 접힌 시트 위 16에 띄운다 */}
      <div
        className={styles.toastArea}
        style={{ bottom: `calc(${body.sheetHeight.collapsed} + var(--space-16))` }}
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
                : { label: "구독하기", onClick: body.goSubscription }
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
