"use client";

import { useAdminReportDetailQuery, useHandleAdminReportMutation } from "../../../_lib/queries";
import { ReportDetailContainer } from "../ReportDetailContainer/ReportDetailContainer";

type ReportDetailScreenProps = {
  /** 주소의 글 번호. 양의 정수가 아니면 null(잘못된 주소)로 보고 실패 화면을 보인다 */
  sharedRecipeId: number | null;
};

/** a4.1 신고 상세를 API 66(상세)·67(처리)에 연결한다 */
export function ReportDetailScreen({ sharedRecipeId }: ReportDetailScreenProps) {
  const detail = useAdminReportDetailQuery(sharedRecipeId);
  const handle = useHandleAdminReportMutation(sharedRecipeId ?? 0);

  return (
    <ReportDetailContainer
      report={detail.data}
      hasError={sharedRecipeId === null || detail.isError}
      // 잘못된 주소(null)는 다시 불러와도 같으므로 버튼을 두지 않는다
      onRetry={sharedRecipeId === null ? undefined : () => void detail.refetch()}
      onAction={(action) => handle.mutateAsync(action)}
      isActionPending={handle.isPending}
    />
  );
}
