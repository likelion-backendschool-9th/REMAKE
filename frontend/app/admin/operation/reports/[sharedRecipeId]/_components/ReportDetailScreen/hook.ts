import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { isApiError } from "@/api/client";

import { adminReportKeys } from "../../../_api/reports";
import type { ReportAction } from "../../../_lib/reports";
import { fetchAdminReportDetail, handleAdminReport } from "./api";

export type ReportDetailScreenOptions = {
  /** 주소의 글 번호. 양의 정수가 아니면 null(잘못된 주소)로 보고 실패 화면을 보인다 */
  sharedRecipeId: number | null;
};

/** 글 하나의 신고 상세(API 66). 글 번호가 없으면(잘못된 주소) 요청하지 않는다 */
function useAdminReportDetailQuery(sharedRecipeId: number | null) {
  return useQuery({
    queryKey: adminReportKeys.detail(sharedRecipeId),
    enabled: sharedRecipeId !== null,
    queryFn: () => fetchAdminReportDetail(sharedRecipeId ?? 0),
  });
}

/**
 * 글의 대기 신고를 처리한다(API 67). 성공하면 목록·상세·대시보드의 미처리 건수를 새로 받는다.
 * 이미 처리된 글(409)이면 화면이 목록·상세를 다시 받도록 목록 캐시를 갱신한다.
 */
function useHandleAdminReportMutation(sharedRecipeId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (result: ReportAction) => handleAdminReport(sharedRecipeId, result),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: adminReportKeys.all });
      void queryClient.invalidateQueries({ queryKey: ["admin", "dashboard"] });
    },
    onError: (error) => {
      if (isApiError(error) && error.code === "REPORT_ALREADY_HANDLED") {
        void queryClient.invalidateQueries({ queryKey: adminReportKeys.all });
      }
    },
  });
}

/** 신고 상세 조회와 처리 요청 */
export function useReportDetailScreen({ sharedRecipeId }: ReportDetailScreenOptions) {
  const detail = useAdminReportDetailQuery(sharedRecipeId);
  const handle = useHandleAdminReportMutation(sharedRecipeId ?? 0);

  return {
    report: detail.data,
    hasError: sharedRecipeId === null || detail.isError,
    // 잘못된 주소(null)는 다시 불러와도 같으므로 버튼을 두지 않는다
    retry: sharedRecipeId === null ? undefined : () => void detail.refetch(),
    handleAction: (action: ReportAction) => handle.mutateAsync(action),
    isActionPending: handle.isPending,
  };
}
