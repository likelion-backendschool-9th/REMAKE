"use client";

import { useState } from "react";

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
import { dayjs } from "@/lib/dayjs";
import { getErrorMessageByCode } from "@/lib/error-messages";

import { MealPlanQuotaNotice } from "../../../../_components/MealPlanQuotaNotice/MealPlanQuotaNotice";
import { MEAL_PLAN_FAIL_NOTICE, MEAL_PURPOSES, MEAL_TYPES } from "../../../../_lib/meal-plan";
import {
  type MealPlanSetupBodyOptions,
  type MealPlanSetupDefaults,
  useMealPlanSetupBody,
  useMealPlanSetupDefaults,
} from "./hook";

import styles from "./mealPlanSetupContainer.module.css";

/** 식사 인원 범위: 가구원 수와 같은 1~50 */
const SERVINGS_MIN = 1;
const SERVINGS_MAX = 50;

const PURPOSE_OPTIONS = MEAL_PURPOSES.map(({ code, label }) => ({ value: code, label }));
const MEAL_OPTIONS = MEAL_TYPES.map(({ code, label }) => ({ value: code, label }));

type MealPlanSetupContainerProps = Omit<MealPlanSetupBodyOptions, "defaults"> & {
  /** 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  defaults?: MealPlanSetupDefaults;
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
  const { defaults, loadError } = useMealPlanSetupDefaults({ defaults: defaultsProp, live });

  return (
    <>
      <SubHeader title="식단표 생성" backHref="/user/meal-plan/calendar" />
      {defaults ? (
        <MealPlanSetupBody defaults={defaults} live={live} {...rest} />
      ) : loadError ? (
        <main className={styles.state}>
          <ResultState
            variant="error"
            title="식단표 생성 정보를 불러오지 못했어요"
            description={loadError.message}
            action={<Button onClick={loadError.retry}>다시 시도</Button>}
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

function MealPlanSetupBody(options: MealPlanSetupBodyOptions) {
  const setup = useMealPlanSetupBody(options);
  const { toast } = setup;

  return (
    <>
      <main className={styles.main}>
        <div className={styles.card}>
          <SettingRow
            label="시작일"
            value={dayjs(setup.startDate).format("YYYY.MM.DD")}
            onClick={() => setup.openSheet("startDate")}
            className={styles.row}
          />
          <SettingRow
            label="식단 목적"
            value={setup.purposeLabel}
            onClick={() => setup.openSheet("purpose")}
            className={styles.row}
          />
          <SettingRow
            label="넣을 끼니"
            value={setup.mealsLabel}
            onClick={() => setup.openSheet("meals")}
            className={styles.row}
          />
          <SettingRow
            label="식사 인원"
            className={styles.stepperRow}
            control={() => (
              <Stepper
                label="식사 인원"
                value={setup.servings}
                min={SERVINGS_MIN}
                max={SERVINGS_MAX}
                formatValue={(value) => `${value}명`}
                onChange={setup.setServings}
              />
            )}
          />
        </div>
        <InfoBox className={styles.info}>
          냉장고 재료 상태에 따라 식단표 일수가 줄어들 수 있어요
        </InfoBox>
      </main>

      <BottomBar
        topNotice={<MealPlanQuotaNotice remaining={options.defaults.remainingPlans} />}
        bottomNotice={MEAL_PLAN_FAIL_NOTICE}
      >
        <Button disabled={!setup.canSubmit} isLoading={setup.isSubmitting} onClick={setup.submit}>
          식단표 만들기
        </Button>
      </BottomBar>

      {setup.sheet === "startDate" && (
        <StartDateSheet
          today={setup.today}
          defaultValue={setup.startDate}
          onClose={setup.closeSheet}
          onConfirm={setup.confirmStartDate}
        />
      )}
      <SelectSheet
        isOpen={setup.sheet === "purpose"}
        onClose={setup.closeSheet}
        title="식단 목적"
        options={PURPOSE_OPTIONS}
        defaultValues={[setup.purpose]}
        onConfirm={([value]) => setup.confirmPurpose(value)}
      />
      <SelectSheet
        isOpen={setup.sheet === "meals"}
        onClose={setup.closeSheet}
        title="넣을 끼니"
        options={MEAL_OPTIONS}
        defaultValues={setup.meals}
        multiple
        onConfirm={setup.confirmMeals}
      />

      {/* 겹침 경고 모달은 피그마에 아직 없다(domain-rules 5 "modal pending"). 문구는 오류 문구표 */}
      <ConfirmModal
        isOpen={setup.isOverlapOpen}
        onClose={() => setup.answerOverlap("cancel")}
        onConfirm={() => setup.answerOverlap("overwrite")}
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
