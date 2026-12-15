"use client";

import { ReportDetailContainer } from "../ReportDetailContainer/ReportDetailContainer";
import { type ReportDetailScreenOptions, useReportDetailScreen } from "./hook";

/** a4.1 신고 상세를 API 66(상세)·67(처리)에 연결한다 */
export function ReportDetailScreen(options: ReportDetailScreenOptions) {
  const { report, hasError, retry, handleAction, isActionPending } = useReportDetailScreen(options);

  return (
    <ReportDetailContainer
      report={report}
      hasError={hasError}
      onRetry={retry}
      onAction={handleAction}
      isActionPending={isActionPending}
    />
  );
}
