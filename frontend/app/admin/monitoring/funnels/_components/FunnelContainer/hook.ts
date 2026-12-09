import { useQuery } from "@tanstack/react-query";

import { useAdminPeriodQuery } from "../../../../_hooks/useAdminPeriodQuery";
import { type AdminPeriod, DEFAULT_ADMIN_PERIOD } from "../../../../_lib/period";
import { adminMonitoringKeys } from "../../../_api/monitoring";
import type { FunnelData } from "../../_lib/funnel";
import { fetchAdminFunnels } from "./api";

export type FunnelContainerOptions = {
  /** 퍼널 값. 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  funnel?: FunnelData;
  /** 불러오기 실패(a0-불러오기 실패와 같은 방식) */
  hasError?: boolean;
  initialPeriod?: AdminPeriod;
};

function useAdminFunnelsQuery(period: AdminPeriod, excludeSeed: boolean, enabled: boolean) {
  return useQuery({
    queryKey: adminMonitoringKeys.funnels(period, excludeSeed),
    enabled,
    queryFn: () => fetchAdminFunnels(period, excludeSeed),
  });
}

/** 기간·"실제 데이터만"(주소)과 퍼널 조회. 미리보기 값이 있으면 요청하지 않는다 */
export function useFunnelContainer({
  funnel,
  hasError = false,
  initialPeriod = DEFAULT_ADMIN_PERIOD,
}: FunnelContainerOptions) {
  // 기간·"실제 데이터만"은 주소에 둔다(새로고침·주소 공유해도 유지). 미리보기는 initialPeriod로 기본값만 바꾼다
  const { period, excludeSeed, setPeriod, setExcludeSeed } = useAdminPeriodQuery(initialPeriod);
  const remote = useAdminFunnelsQuery(period, excludeSeed, funnel === undefined && !hasError);

  return {
    period,
    excludeSeed,
    setPeriod,
    setExcludeSeed,
    data: funnel ?? remote.data,
    failed: hasError || remote.isError,
    retry: () => void remote.refetch(),
  };
}
