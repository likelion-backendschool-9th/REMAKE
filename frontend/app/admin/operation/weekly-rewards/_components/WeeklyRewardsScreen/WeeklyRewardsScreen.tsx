"use client";

import { useEffect } from "react";

import { parseAsString, useQueryState } from "nuqs";

import { useAdminWeeklyRewardsQuery } from "../../_lib/queries";
import { WeeklyRewardsContainer } from "../WeeklyRewardsContainer/WeeklyRewardsContainer";

/** a7 랭킹·보상을 API 71에 연결한다. 주 선택은 주소(?week=)에 두고, 주가 바뀌면 그 주만 다시 받는다 */
export function WeeklyRewardsScreen() {
  const [week, setWeek] = useQueryState("week", parseAsString);
  const query = useAdminWeeklyRewardsQuery(week ?? undefined);

  // 첫 응답의 주 시작일을 주소에 넣어 칩 선택과 URL을 맞춘다(이미 week가 있으면 건드리지 않는다)
  useEffect(() => {
    if (week || !query.data?.week.weekStart) return;
    void setWeek(query.data.week.weekStart);
  }, [week, query.data, setWeek]);

  return (
    <WeeklyRewardsContainer
      weeks={query.data?.weeks}
      week={query.data?.week}
      history={query.data?.history}
      hasError={query.isError && !query.data}
      onRetry={() => void query.refetch()}
    />
  );
}
