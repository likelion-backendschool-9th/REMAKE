import { useQuery } from "@tanstack/react-query";

import type { AdminPeriod } from "../../_lib/period";
import { adminMonitoringKeys, fetchAdminDashboard } from "../_api/monitoring";

/** 대시보드 지표(API 61). 대시보드 화면과 AdminGate(사이드 메뉴의 대기 신고 수)가 같이 쓴다 */
export function useAdminDashboardQuery(
  period: AdminPeriod,
  excludeSeed: boolean,
  enabled: boolean,
) {
  return useQuery({
    queryKey: adminMonitoringKeys.dashboard(period, excludeSeed),
    enabled,
    queryFn: () => fetchAdminDashboard(period, excludeSeed),
  });
}
