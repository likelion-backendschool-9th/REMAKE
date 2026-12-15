import { useQuery } from "@tanstack/react-query";

import { useAdminPeriodQuery } from "../../../../_hooks/useAdminPeriodQuery";
import type { MetricsTab } from "../../../../_lib/admin-menu";
import { type AdminPeriod, DEFAULT_ADMIN_PERIOD } from "../../../../_lib/period";
import { adminMonitoringKeys } from "../../../_api/monitoring";
import type { MetricsTabData } from "../../_lib/metrics";
import { fetchAdminMetrics } from "./api";

export type MetricsContainerOptions = {
  tab: MetricsTab;
  /** 탭 값. 없으면 불러오는 중(a0-로딩). 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  metrics?: MetricsTabData;
  /** 불러오기 실패(a0-불러오기 실패) */
  hasError?: boolean;
  /** 처음 고른 기간. 기본 최근 7일 */
  initialPeriod?: AdminPeriod;
};

function useAdminMetricsQuery(
  tab: MetricsTab,
  period: AdminPeriod,
  excludeSeed: boolean,
  enabled: boolean,
) {
  return useQuery({
    queryKey: adminMonitoringKeys.metrics(tab, period, excludeSeed),
    enabled,
    queryFn: () => fetchAdminMetrics(tab, period, excludeSeed),
  });
}

/** 기간·"실제 데이터만"(주소)과 탭 지표 조회. 미리보기 값이 있으면 요청하지 않는다 */
export function useMetricsContainer({
  tab,
  metrics,
  hasError = false,
  initialPeriod = DEFAULT_ADMIN_PERIOD,
}: MetricsContainerOptions) {
  const { period, excludeSeed, setPeriod, setExcludeSeed } = useAdminPeriodQuery(initialPeriod);
  const remote = useAdminMetricsQuery(tab, period, excludeSeed, metrics === undefined && !hasError);

  return {
    period,
    excludeSeed,
    setPeriod,
    setExcludeSeed,
    data: metrics ?? remote.data,
    failed: hasError || remote.isError,
    retry: () => void remote.refetch(),
  };
}
