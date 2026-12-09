import { useEffect } from "react";

import { useQuery } from "@tanstack/react-query";
import { parseAsString, useQueryState } from "nuqs";

import { adminWeeklyRewardKeys, fetchAdminWeeklyRewards } from "./api";

function useAdminWeeklyRewardsQuery(week: string | undefined) {
  return useQuery({
    queryKey: adminWeeklyRewardKeys.week(week),
    queryFn: () => fetchAdminWeeklyRewards(week),
  });
}

/** 주 선택(주소 ?week=)과 그 주의 랭킹·보상 조회. 주가 바뀌면 그 주만 다시 받는다 */
export function useWeeklyRewardsScreen() {
  const [week, setWeek] = useQueryState("week", parseAsString);
  const query = useAdminWeeklyRewardsQuery(week ?? undefined);

  // 첫 응답의 주 시작일을 주소에 넣어 칩 선택과 URL을 맞춘다(이미 week가 있으면 건드리지 않는다)
  useEffect(() => {
    if (week || !query.data?.week.weekStart) return;
    void setWeek(query.data.week.weekStart);
  }, [week, query.data, setWeek]);

  return {
    weeks: query.data?.weeks,
    week: query.data?.week,
    history: query.data?.history,
    hasError: query.isError && !query.data,
    retry: () => void query.refetch(),
  };
}
