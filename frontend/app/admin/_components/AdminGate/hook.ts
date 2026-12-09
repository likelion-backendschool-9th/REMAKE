import { useEffect, useState } from "react";

import { useQueryClient } from "@tanstack/react-query";

import { isApiError } from "@/api/client";
import { profileKeys } from "@/api/profile";
import { useProfileQuery } from "@/hooks/profile";

import { DEFAULT_ADMIN_PERIOD } from "../../_lib/period";
import { useAdminDashboardQuery } from "../../monitoring/_hooks/useAdminDashboardQuery";

/**
 * 운영자 화면을 열지 정한다. 프로필 role이 ADMIN이고 어드민 API가 403을 주지 않았을 때만 연다.
 * 대기 신고 수는 대시보드(API 61)의 pendingReportCount를 쓴다.
 */
export function useAdminGate() {
  const profile = useProfileQuery();
  const deniedByApi = useAdminApiForbidden();
  const isAdmin = profile.data?.role === "ADMIN" && !deniedByApi;
  const dashboard = useAdminDashboardQuery(DEFAULT_ADMIN_PERIOD, true, isAdmin);

  return {
    isChecking: profile.isPending,
    /** 권한 거절(401·403)이 아닌 프로필 조회 실패 */
    loadError:
      profile.isError && !isDenied(profile.error) ? { retry: () => void profile.refetch() } : null,
    isAdmin,
    pendingReportCount: dashboard.data?.pendingReportCount ?? 0,
  };
}

/** 어드민 조회(키가 "admin"으로 시작)·처리 요청이 403 FORBIDDEN을 받았는지 지켜본다 */
function useAdminApiForbidden(): boolean {
  const queryClient = useQueryClient();
  const [isForbidden, setForbidden] = useState(false);

  useEffect(() => {
    const deny = (error: unknown) => {
      if (!isForbiddenError(error)) return;
      setForbidden(true);
      void queryClient.invalidateQueries({ queryKey: profileKeys.all });
    };
    const stopQueries = queryClient.getQueryCache().subscribe((event) => {
      if (
        event.type === "updated" &&
        event.action.type === "error" &&
        event.query.queryKey[0] === "admin"
      ) {
        deny(event.action.error);
      }
    });
    // 운영자 화면에서 부르는 처리 요청은 어드민 API뿐이다(신고 처리·횟수 조정)
    const stopMutations = queryClient.getMutationCache().subscribe((event) => {
      if (event.type === "updated" && event.action.type === "error") deny(event.action.error);
    });
    return () => {
      stopQueries();
      stopMutations();
    };
  }, [queryClient]);

  return isForbidden;
}

function isForbiddenError(error: unknown): boolean {
  return isApiError(error) && (error.status === 403 || error.code === "FORBIDDEN");
}

function isDenied(error: unknown): boolean {
  return (
    isApiError(error) &&
    (error.status === 401 || error.status === 403 || error.code === "FORBIDDEN")
  );
}
