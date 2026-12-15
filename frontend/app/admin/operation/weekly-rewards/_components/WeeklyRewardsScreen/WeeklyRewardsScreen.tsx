"use client";

import { WeeklyRewardsContainer } from "../WeeklyRewardsContainer/WeeklyRewardsContainer";
import { useWeeklyRewardsScreen } from "./hook";

/** a7 랭킹·보상을 API 71에 연결한다. 주 선택은 주소(?week=)에 두고, 주가 바뀌면 그 주만 다시 받는다 */
export function WeeklyRewardsScreen() {
  const { weeks, week, history, hasError, retry } = useWeeklyRewardsScreen();

  return (
    <WeeklyRewardsContainer
      weeks={weeks}
      week={week}
      history={history}
      hasError={hasError}
      onRetry={retry}
    />
  );
}
