"use client";

import { LoadMore } from "@/components/LoadMore/LoadMore";

import { useReportTabQuery } from "../../_hooks/useReportTabQuery";
import { useAdminReportListQuery } from "../../_lib/queries";
import { ReportListContainer } from "../ReportListContainer/ReportListContainer";

/** a4 신고 관리를 API 65에 연결한다. 탭은 주소(?tab=done)에 두고, 목록은 화면 끝에서 다음 페이지를 받는다 */
export function ReportListScreen() {
  const { tab } = useReportTabQuery();
  const list = useAdminReportListQuery(tab);

  return (
    <ReportListContainer
      pending={list.pending}
      done={list.done}
      pendingCount={list.pendingCount}
      hasError={list.isError}
      onRetry={() => void list.query.refetch()}
      footer={<LoadMore query={list.query} errorMessage="신고 목록을 더 불러오지 못했어요" />}
    />
  );
}
