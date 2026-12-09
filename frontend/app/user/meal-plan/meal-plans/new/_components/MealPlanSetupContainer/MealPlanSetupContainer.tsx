"use client";

import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";

import { useQueryClient } from "@tanstack/react-query";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { ConfirmModal } from "@/components/ConfirmModal/ConfirmModal";
import { InfoBox } from "@/components/InfoBox/InfoBox";
import { InputSheet } from "@/components/InputSheet/InputSheet";
import { ResultState } from "@/components/ResultState/ResultState";
import { SelectSheet } from "@/components/SelectSheet/SelectSheet";
import { SettingRow } from "@/components/SettingRow/SettingRow";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { Stepper } from "@/components/Stepper/Stepper";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { Toast } from "@/components/Toast/Toast";
import { type WheelOption, WheelPicker } from "@/components/WheelPicker/WheelPicker";
import { useScreen } from "@/hooks/useScreen";
import { useTimedToast } from "@/hooks/useTimedToast";
import { isApiError } from "@/lib/api/client";
import { dayjs, todayInKst } from "@/lib/dayjs";
import { getErrorMessage, getErrorMessageByCode } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { showFlashToast } from "@/lib/flash-toast";
import { pushBack } from "@/lib/nav-transition";
import { useGenerateMealPlanMutation } from "@/lib/queries/meal-plans";
import { useProfileQuery } from "@/lib/queries/profile";
import { usageQuotaKeys, useUsageQuotasQuery } from "@/lib/queries/usage-quotas";

import { MealPlanQuotaNotice } from "../../../../_components/MealPlanQuotaNotice/MealPlanQuotaNotice";
import {
  MEAL_PLAN_FAIL_NOTICE,
  MEAL_PURPOSES,
  MEAL_TYPES,
  type MealPurpose,
  type MealType,
} from "../../../../_lib/meal-plan";

import styles from "./MealPlanSetupContainer.module.css";

/** 식사 인원 범위: 가구원 수와 같은 1~50 */
const SERVINGS_MIN = 1;
const SERVINGS_MAX = 50;

const PURPOSE_OPTIONS = MEAL_PURPOSES.map(({ code, label }) => ({ value: code, label }));
const MEAL_OPTIONS = MEAL_TYPES.map(({ code, label }) => ({ value: code, label }));

/** 접수(202) 뒤 가는 곳: 냉장고(인덱스). 식단표 생성 중 화면은 없다(domain-rules 5) */
const FRIDGE_PATH = "/user/fridge/ingredients";
/** 접수 뒤 냉장고에서 띄우는 토스트(domain-rules 5) */
const ACCEPTED_TOAST = "식단을 완성하면 알림을 보내 드려요";

type SetupSheet = "startDate" | "purpose" | "meals";

/** 생성 화면 처음 값(API 5의 가구원 수·마지막 식단 목적, API 27의 남은 횟수) */
export type MealPlanSetupDefaults = {
  remainingPlans: number;
  householdSize: number;
  lastPurpose: MealPurpose | null;
};

type MealPlanSetupContainerProps = {
  /** 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  defaults?: MealPlanSetupDefaults;
  /** 처음 시작일("2026-11-18"). 미리보기용, 기본은 오늘 */
  initialStartDate?: string;
  /** 처음부터 열어 둘 시트. 미리보기용 */
  initialSheet?: SetupSheet | null;
  /** 겹침 경고 모달로 시작. 미리보기용(API 38의 409 MEAL_PLAN_OVERLAP) */
  initialOverlapOpen?: boolean;
  /**
   * true면 처음 값을 API 5(프로필)·27(남은 횟수)에서 받고, "식단표 만들기"가 API 38을 보낸다.
   * 미리보기(app/dev)는 false라 요청을 보내지 않는다
   */
  live?: boolean;
};

/**
 * p5.1 식단표 생성. 시작일(오늘부터)·식단 목적(하나)·넣을 끼니(여러 개)·식사 인원을 고르고 "식단표 만들기"(domain-rules 5).
 * 만들기를 누르면 API 38(202)을 보내고 바로 냉장고로 가서 "식단을 완성하면 알림을 보내 드려요" 토스트. 생성 중 화면은 없다.
 * 겹치면 409 MEAL_PLAN_OVERLAP → 겹침 경고 모달 → "덮어쓰기"면 overwrite로 다시 보낸다. 그 밖의 실패는 오류 토스트.
 * 상태: 불러오는 중 / 불러오기 실패 / 기본 / 시작일·목적·끼니 시트 / 겹침 경고 모달 / 남은 횟수 0(버튼 꺼짐).
 */
export function MealPlanSetupContainer({
  defaults: defaultsProp,
  live = false,
  ...rest
}: MealPlanSetupContainerProps) {
  const profileQuery = useProfileQuery({ enabled: live && !defaultsProp });
  const quotaQuery = useUsageQuotasQuery({ enabled: live && !defaultsProp });
  const profile = profileQuery.data;
  const quota = quotaQuery.data;
  const defaults: MealPlanSetupDefaults | undefined =
    defaultsProp ??
    (live && profile && quota
      ? {
          remainingPlans: quota.mealPlan.remaining,
          householdSize: profile.householdSize ?? 1,
          lastPurpose: isMealPurpose(profile.lastMealPurpose) ? profile.lastMealPurpose : null,
        }
      : undefined);
  const isLoadError = live && !defaultsProp && (profileQuery.isError || quotaQuery.isError);

  return (
    <>
      <SubHeader title="식단표 생성" backHref="/user/meal-plan/calendar" />
      {defaults ? (
        <MealPlanSetupBody defaults={defaults} live={live} {...rest} />
      ) : isLoadError ? (
        <main className={styles.state}>
          <ResultState
            variant="error"
            title="식단표 생성 정보를 불러오지 못했어요"
            description={getErrorMessage(profileQuery.error ?? quotaQuery.error)}
            action={
              <Button
                onClick={() => {
                  void profileQuery.refetch();
                  void quotaQuery.refetch();
                }}
              >
                다시 시도
              </Button>
            }
          />
        </main>
      ) : (
        <main className={styles.main} aria-busy="true">
          <Skeleton width="100%" height="17rem" radius="var(--radius-lg)" />
        </main>
      )}
    </>
  );
}

function isMealPurpose(value: string | null | undefined): value is MealPurpose {
  return MEAL_PURPOSES.some((purpose) => purpose.code === value);
}

function MealPlanSetupBody({
  defaults,
  initialStartDate,
  initialSheet = null,
  initialOverlapOpen = false,
  live = false,
}: Omit<MealPlanSetupContainerProps, "defaults"> & { defaults: MealPlanSetupDefaults }) {
  const router = useRouter();
  const queryClient = useQueryClient();
  const generate = useGenerateMealPlanMutation();
  const toast = useTimedToast<string>();
  // 오늘은 값이 온 뒤에 읽는다(미리 그리는 빈 화면에서는 시각을 읽지 않음, cacheComponents). 서버와 같은 KST 날짜로 센다
  const [today] = useState(() => todayInKst());
  const [startDate, setStartDate] = useState(initialStartDate ?? today);
  const [purpose, setPurpose] = useState<MealPurpose>(defaults.lastPurpose ?? "BALANCED");
  const [meals, setMeals] = useState<MealType[]>(["BREAKFAST", "LUNCH", "DINNER"]);
  const [servings, setServings] = useState(defaults.householdSize);
  const [sheet, setSheet] = useState<SetupSheet | null>(initialSheet);
  const [isOverlapOpen, setIsOverlapOpen] = useState(initialOverlapOpen);
  /** 겹치는 날 수(409 details.overlappingDates). E78 속성 */
  const [overlapDayCount, setOverlapDayCount] = useState(0);
  // 겹침 경고 모달은 주소가 없는 화면이라 열린 동안 화면 코드를 바꾼다(screen_viewed, X-Screen)
  useScreen("meal_plan_overlap_modal", isOverlapOpen);

  // E51: 실제 화면에서 처음 값이 준비됐을 때 한 번(StrictMode에서 두 번 돌지 않게)
  const setupViewedRef = useRef(false);
  useEffect(() => {
    if (!live || setupViewedRef.current) return;
    setupViewedRef.current = true;
    track("meal_plan_setup_viewed", { remaining_quota: defaults.remainingPlans });
  }, [live, defaults.remainingPlans]);

  const closeSheet = () => setSheet(null);
  // 횟수 소진은 식단표 화면(p5)에서 알린다: 시트의 +를 꺼진 색으로 두고 누르면 스낵바(피그마 6313:4528, #326).
  // 이 화면은 따로 소진 화면 없이 남은 횟수가 0이면 "식단표 만들기"를 끈다(다른 기기에서 다 쓴 경우 등)
  const canSubmit = defaults.remainingPlans > 0 && meals.length > 0;
  const purposeLabel = MEAL_PURPOSES.find((item) => item.code === purpose)?.label;
  const mealsLabel = MEAL_TYPES.filter((meal) => meals.includes(meal.code))
    .map((meal) => meal.label)
    .join(" · ");

  const submit = (overwrite: boolean) => {
    if (!live) {
      // 미리보기: 요청 없이 접수된 것처럼 냉장고로 간다
      setIsOverlapOpen(false);
      pushBack(router, FRIDGE_PATH);
      return;
    }
    if (generate.isPending) return;
    if (!overwrite) {
      // E52: "식단표 만들기"를 누를 때 한 번. 겹침 뒤 덮어쓰기 재요청은 E78로 남긴다
      track("meal_plan_generate_started", {
        meal_purpose: purpose.toLowerCase() as Lowercase<MealPurpose>,
        meal_type_count: meals.length,
        servings,
        start_offset_days: dayjs(startDate).diff(dayjs(today), "day"),
      });
    }
    generate.mutate(
      { startDate, purpose, mealTypes: meals, servings, overwrite },
      {
        onSuccess: () => {
          setIsOverlapOpen(false);
          // 202는 접수일 뿐이다. 완성·실패는 알림으로 온다
          showFlashToast(ACCEPTED_TOAST);
          pushBack(router, FRIDGE_PATH);
        },
        onError: (error) => {
          if (isApiError(error) && error.code === "MEAL_PLAN_OVERLAP") {
            const dates = error.details.overlappingDates;
            setOverlapDayCount(Array.isArray(dates) ? dates.length : 0);
            setIsOverlapOpen(true);
            return;
          }
          setIsOverlapOpen(false);
          // 횟수가 그새 바뀌었으면(다른 기기에서 생성 등) 남은 횟수를 다시 받는다
          if (isApiError(error) && error.code === "MEAL_PLAN_LIMIT_EXCEEDED") {
            void queryClient.invalidateQueries({ queryKey: usageQuotaKeys.all });
          }
          trackErrorShown(error);
          toast.show(getErrorMessage(error));
        },
      },
    );
  };

  const answerOverlap = (choice: "overwrite" | "cancel") => {
    if (live) {
      track("meal_plan_overlap_answered", {
        overlap_day_count: overlapDayCount,
        overlap_choice: choice,
      });
    }
    if (choice === "overwrite") submit(true);
    else setIsOverlapOpen(false);
  };

  return (
    <>
      <main className={styles.main}>
        <div className={styles.card}>
          <SettingRow
            label="시작일"
            value={dayjs(startDate).format("YYYY.MM.DD")}
            onClick={() => setSheet("startDate")}
            className={styles.row}
          />
          <SettingRow
            label="식단 목적"
            value={purposeLabel}
            onClick={() => setSheet("purpose")}
            className={styles.row}
          />
          <SettingRow
            label="넣을 끼니"
            value={mealsLabel}
            onClick={() => setSheet("meals")}
            className={styles.row}
          />
          <SettingRow
            label="식사 인원"
            className={styles.stepperRow}
            control={() => (
              <Stepper
                label="식사 인원"
                value={servings}
                min={SERVINGS_MIN}
                max={SERVINGS_MAX}
                formatValue={(value) => `${value}명`}
                onChange={setServings}
              />
            )}
          />
        </div>
        <InfoBox className={styles.info}>
          냉장고 재료 상태에 따라 식단표 일수가 줄어들 수 있어요
        </InfoBox>
      </main>

      <BottomBar
        topNotice={<MealPlanQuotaNotice remaining={defaults.remainingPlans} />}
        bottomNotice={MEAL_PLAN_FAIL_NOTICE}
      >
        <Button
          disabled={!canSubmit}
          isLoading={generate.isPending && !isOverlapOpen}
          onClick={() => submit(false)}
        >
          식단표 만들기
        </Button>
      </BottomBar>

      {sheet === "startDate" && (
        <StartDateSheet
          today={today}
          defaultValue={startDate}
          onClose={closeSheet}
          onConfirm={(date) => {
            setStartDate(date);
            closeSheet();
          }}
        />
      )}
      <SelectSheet
        isOpen={sheet === "purpose"}
        onClose={closeSheet}
        title="식단 목적"
        options={PURPOSE_OPTIONS}
        defaultValues={[purpose]}
        onConfirm={([value]) => {
          if (value) setPurpose(value);
          closeSheet();
        }}
      />
      <SelectSheet
        isOpen={sheet === "meals"}
        onClose={closeSheet}
        title="넣을 끼니"
        options={MEAL_OPTIONS}
        defaultValues={meals}
        multiple
        onConfirm={(values) => {
          setMeals(values);
          closeSheet();
        }}
      />

      {/* 겹침 경고 모달은 피그마에 아직 없다(domain-rules 5 "modal pending"). 문구는 오류 문구표 */}
      <ConfirmModal
        isOpen={isOverlapOpen}
        onClose={() => answerOverlap("cancel")}
        onConfirm={() => answerOverlap("overwrite")}
        title="식단표 덮어쓰기"
        message={getErrorMessageByCode("MEAL_PLAN_OVERLAP")}
        confirmLabel="덮어쓰기"
      />

      {/* 문구를 바꿔 끼우면 읽히도록 항상 그려 두는 영역(blueprint §6.3). 아래 버튼 영역 위에 뜬다 */}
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

function range(from: number, to: number, label: (n: number) => string): WheelOption[] {
  return Array.from({ length: to - from + 1 }, (_, i) => ({
    value: String(from + i),
    label: label(from + i),
  }));
}

/**
 * 피그마 식단표-식단 레시피 설정-시작일: "시작일" 입력 시트, 연(2자리)·월·일 휠 3열, "수정".
 * 오늘 이전 날짜는 휠에 아예 보이지 않는다(시작일은 오늘부터, domain-rules 5):
 * 올해면 이번 달부터, 이번 달이면 오늘부터. 범위를 벗어난 값은 WheelPicker가 가장 가까운 값으로 맞춘다.
 */
function StartDateSheet({
  today,
  defaultValue,
  onClose,
  onConfirm,
}: {
  today: string;
  defaultValue: string;
  onClose: () => void;
  onConfirm: (date: string) => void;
}) {
  const start = dayjs(defaultValue);
  const [year, setYear] = useState(String(start.year()));
  const [month, setMonth] = useState(String(start.month() + 1));
  const [day, setDay] = useState(String(start.date()));
  const todayValue = dayjs(today);
  const thisYear = todayValue.year();
  const isThisYear = Number(year) === thisYear;
  const isThisMonth = isThisYear && Number(month) === todayValue.month() + 1;
  const firstMonth = isThisYear ? todayValue.month() + 1 : 1;
  const firstDay = isThisMonth ? todayValue.date() : 1;
  const daysInMonth = dayjs(`${year}-${month.padStart(2, "0")}-01`).daysInMonth();

  const handleConfirm = () => {
    const picked = dayjs(`${year}-${month.padStart(2, "0")}-${day.padStart(2, "0")}`).format(
      "YYYY-MM-DD",
    );
    // 휠이 오늘 이전을 보여 주지 않지만, 값이 맞춰지기 전에 누른 경우를 위해 한 번 더 막는다
    onConfirm(picked < today ? today : picked);
  };

  return (
    <InputSheet
      isOpen
      onClose={onClose}
      title="시작일"
      footer={
        <Button size="md" onClick={handleConfirm}>
          수정
        </Button>
      }
    >
      <WheelPicker
        columns={[
          {
            label: "연도",
            options: range(thisYear, thisYear + 1, (n) => String(n).slice(-2)),
            value: year,
            onChange: setYear,
          },
          { label: "월", options: range(firstMonth, 12, String), value: month, onChange: setMonth },
          {
            label: "일",
            options: range(firstDay, daysInMonth, String),
            value: day,
            onChange: setDay,
          },
        ]}
      />
    </InputSheet>
  );
}
