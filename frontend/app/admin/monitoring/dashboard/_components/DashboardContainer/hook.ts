import { useAdminPeriodQuery } from "../../../../_hooks/useAdminPeriodQuery";
import { type AdminPeriod, DEFAULT_ADMIN_PERIOD } from "../../../../_lib/period";
import { useAdminDashboardQuery } from "../../../_hooks/useAdminDashboardQuery";
import type { DashboardData } from "../../_lib/dashboard";

export type DashboardContainerOptions = {
  /** 대시보드 값. 없으면 불러오는 중(a0-로딩). 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  dashboard?: DashboardData;
  /** 불러오기 실패(a0-불러오기 실패) */
  hasError?: boolean;
  /** 처음 고른 기간. 기본 최근 7일 */
  initialPeriod?: AdminPeriod;
};

/** 기간·"실제 데이터만"(주소)과 대시보드 조회. 미리보기 값이 있으면 요청하지 않는다 */
export function useDashboardContainer({
  dashboard,
  hasError = false,
  initialPeriod = DEFAULT_ADMIN_PERIOD,
}: DashboardContainerOptions) {
  // 기간·"실제 데이터만"은 주소에 둔다(새로고침·주소 공유해도 유지). 미리보기는 initialPeriod로 기본값만 바꾼다
  const { period, excludeSeed, setPeriod, setExcludeSeed } = useAdminPeriodQuery(initialPeriod);
  const remote = useAdminDashboardQuery(period, excludeSeed, dashboard === undefined && !hasError);

  return {
    period,
    excludeSeed,
    setPeriod,
    setExcludeSeed,
    data: dashboard ?? remote.data,
    failed: hasError || remote.isError,
    retry: () => void remote.refetch(),
  };
}
