import { parseAsString, useQueryState } from "nuqs";

import type { RewardHistory, WeeklyReward, WeeklyRewardsData } from "../../_lib/weekly-rewards";

export type WeeklyRewardsContainerOptions = {
  /** API 연동: 확정된 주 시작일 목록 */
  weeks?: string[];
  /** API 연동: 지금 고른 주의 상세 */
  week?: WeeklyReward;
  /** API 연동: 확정 주 보상 이력 */
  history?: RewardHistory[];
  /**
   * 미리보기(app/dev) 전용. 여러 주를 한꺼번에 두고 칩으로 고른다.
   * API 연동 화면에서는 쓰지 않는다.
   */
  data?: WeeklyRewardsData;
  initialWeek?: string;
  hasError?: boolean;
};

/** 주 선택 칩(주소 ?week=)과 고른 주의 보상. 미리보기는 weeksData에서 고른다 */
export function useWeeklyRewardsContainer({
  weeks: weeksProp,
  week: weekProp,
  history: historyProp,
  data,
  initialWeek,
  hasError = false,
}: WeeklyRewardsContainerOptions) {
  const weekOptions = weeksProp ?? data?.weeks ?? [];
  const [week, setWeek] = useQueryState(
    "week",
    parseAsString.withDefault(initialWeek ?? weekProp?.weekStart ?? weekOptions[0] ?? ""),
  );
  // 미리보기는 weeksData에서 고르고, API는 주소의 주와 응답 주가 같을 때만 그 주를 쓴다
  const selected =
    data?.weeksData?.find((item) => item.weekStart === week) ??
    (weekProp && (!week || weekProp.weekStart === week) ? weekProp : undefined);
  const history = historyProp ?? data?.history ?? [];
  // 첫 응답 전, 또는 칩으로 다른 주를 고른 뒤 새 응답이 오기 전
  const waitingForWeek =
    !hasError && !data?.weeksData && (!weekProp || (Boolean(week) && weekProp.weekStart !== week));

  return {
    weekOptions,
    week,
    selectWeek: (value: string) => void setWeek(value),
    selected,
    history,
    waitingForWeek,
  };
}
