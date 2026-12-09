import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";

import { useMutation, useQueryClient } from "@tanstack/react-query";

import { isApiError } from "@/api/client";
import { mealPlanKeys } from "@/api/meal-plans";
import { notificationSummaryOptions } from "@/api/notifications";
import { usageQuotaKeys } from "@/api/usage-quotas";
import { useProfileQuery } from "@/hooks/profile";
import { useUsageQuotasQuery } from "@/hooks/usage-quotas";
import { useScreen } from "@/hooks/useScreen";
import { useTimedToast } from "@/hooks/useTimedToast";
import { dayjs, todayInKst } from "@/lib/dayjs";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { showFlashToast } from "@/lib/flash-toast";
import { startMealPlanWatch } from "@/lib/meal-plan-generation-watch";
import { pushBack } from "@/lib/nav-transition";

import {
  MEAL_PURPOSES,
  MEAL_TYPES,
  type MealPurpose,
  type MealType,
} from "../../../../_lib/meal-plan";
import { generateMealPlan } from "./api";

/** 접수(202) 뒤 가는 곳: 냉장고(인덱스). 식단표 생성 중 화면은 없다(domain-rules 5) */
const FRIDGE_PATH = "/user/fridge/ingredients";
/** 접수 뒤 냉장고에서 띄우는 토스트(domain-rules 5) */
const ACCEPTED_TOAST = "식단을 완성하면 알림을 보내 드려요";

export type SetupSheet = "startDate" | "purpose" | "meals";

/** 생성 화면 처음 값(API 5의 가구원 수·마지막 식단 목적, API 27의 남은 횟수) */
export type MealPlanSetupDefaults = {
  remainingPlans: number;
  householdSize: number;
  lastPurpose: MealPurpose | null;
};

/**
 * 식단표 생성 접수(API 38). 횟수는 서버 작업이 성공해야 차감되므로 여기서 남은 횟수 캐시를 바꾸지 않는다.
 * 달력은 다음에 열 때 새로 받는다
 */
function useGenerateMealPlanMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: generateMealPlan,
    onSuccess: (data) => {
      // 완료·실패 알림이 올 때까지 MealPlanWatchHost가 요약을 자주 다시 받는다(#480).
      // seenLatestId는 접수 직전 캐시의 최신 알림 id. 그다음 새 id + 결과 type일 때만 토스트를 띄운다.
      const summary = queryClient.getQueryData(notificationSummaryOptions.queryKey);
      startMealPlanWatch(data.mealPlanId, summary?.latestId ?? null);
      // 오래된 요약 캐시가 감시를 어지럽히지 않게 다시 받는다(알림 목록에서 unread만 바뀐 캐시 등)
      void queryClient.invalidateQueries({ queryKey: notificationSummaryOptions.queryKey });
      return queryClient.invalidateQueries({ queryKey: mealPlanKeys.all });
    },
  });
}

function isMealPurpose(value: string | null | undefined): value is MealPurpose {
  return MEAL_PURPOSES.some((purpose) => purpose.code === value);
}

/**
 * 생성 화면 처음 값. 미리보기 값(defaults)이 없고 live면 프로필(API 5)·남은 횟수(API 27)를 받아 만든다.
 * 둘 중 하나라도 받지 못했으면 loadError(문구 + 둘 다 다시 받기)
 */
export function useMealPlanSetupDefaults({
  defaults: defaultsProp,
  live,
}: {
  defaults?: MealPlanSetupDefaults;
  live: boolean;
}) {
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

  return {
    defaults,
    /** 처음 값을 받지 못함. 없으면 null */
    loadError: isLoadError
      ? {
          message: getErrorMessage(profileQuery.error ?? quotaQuery.error),
          retry: () => {
            void profileQuery.refetch();
            void quotaQuery.refetch();
          },
        }
      : null,
  };
}

export type MealPlanSetupBodyOptions = {
  defaults: MealPlanSetupDefaults;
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
 * 생성 화면 본문의 상태와 동작: 시작일·목적·끼니·인원, 시트, 생성 접수(API 38)와 겹침 경고 모달,
 * 진입·생성·겹침 답 이벤트(E51·E52·E78).
 */
export function useMealPlanSetupBody({
  defaults,
  initialStartDate,
  initialSheet = null,
  initialOverlapOpen = false,
  live = false,
}: MealPlanSetupBodyOptions) {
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

  return {
    today,
    startDate,
    /** 시작일 시트에서 고른 날로 바꾸고 시트를 닫는다 */
    confirmStartDate: (date: string) => {
      setStartDate(date);
      closeSheet();
    },
    purpose,
    purposeLabel,
    /** 목적 시트에서 고른 값으로 바꾸고 시트를 닫는다 */
    confirmPurpose: (value: MealPurpose | undefined) => {
      if (value) setPurpose(value);
      closeSheet();
    },
    meals,
    mealsLabel,
    /** 끼니 시트에서 고른 값으로 바꾸고 시트를 닫는다 */
    confirmMeals: (values: MealType[]) => {
      setMeals(values);
      closeSheet();
    },
    servings,
    setServings,
    sheet,
    openSheet: setSheet,
    closeSheet,
    canSubmit,
    isSubmitting: generate.isPending && !isOverlapOpen,
    submit: () => submit(false),
    isOverlapOpen,
    answerOverlap,
    toast,
  };
}
