"use client";

import { LoadMore } from "@/components/LoadMore/LoadMore";

import { ReportListContainer } from "../ReportListContainer/ReportListContainer";
import { useReportListScreen } from "./hook";

/** a4 신고 관리를 API 65에 연결한다. 탭은 주소(?tab=done)에 두고, 목록은 화면 끝에서 다음 페이지를 받는다 */
export function ReportListScreen() {
  const { query, isError, pendingCount, pending, done, retry } = useReportListScreen();

  return (
    <ReportListContainer
      pending={pending}
      done={done}
      pendingCount={pendingCount}
      hasError={isError}
      onRetry={retry}
      footer={<LoadMore query={query} errorMessage="신고 목록을 더 불러오지 못했어요" />}
    />
  );
}
