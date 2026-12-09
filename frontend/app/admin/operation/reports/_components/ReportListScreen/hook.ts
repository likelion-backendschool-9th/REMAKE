import { useInfiniteQuery } from "@tanstack/react-query";

import { adminReportKeys, type ListStatus } from "../../_api/reports";
import { useReportTabQuery } from "../../_hooks/useReportTabQuery";
import type { ReportTab } from "../../_lib/reports";
import { type AdminReportList, fetchAdminReportPage, toDoneItem, toPendingItem } from "./api";

/** 처리 대기·처리 완료 목록(API 65). 탭이 바뀌면 그 상태의 첫 페이지부터 받는다 */
function useAdminReportListQuery(tab: ReportTab) {
  const status: ListStatus = tab === "pending" ? "PENDING" : "DONE";
  const query = useInfiniteQuery({
    queryKey: adminReportKeys.list(status),
    initialPageParam: 0,
    queryFn: ({ pageParam }): Promise<AdminReportList> => fetchAdminReportPage(status, pageParam),
    getNextPageParam: (last) => (last.hasNext ? last.page + 1 : undefined),
  });

  const rows = query.data?.pages.flatMap((page) => page.content) ?? [];
  return {
    query,
    /** 첫 페이지도 못 받았을 때만 실패로 본다(다음 페이지 실패는 LoadMore가 처리) */
    isError: query.isError && !query.data,
    /** 메뉴 숫자와 같은 값. 어느 탭에서도 서버가 준 값을 쓴다 */
    pendingCount: query.data?.pages[0]?.pendingCount,
    /** 불러오는 중이면 undefined(표가 줄 자리를 보인다) */
    pending: tab === "pending" && query.data ? rows.map(toPendingItem) : undefined,
    done: tab === "done" && query.data ? rows.map(toDoneItem) : undefined,
  };
}

/** 주소의 탭(?tab=done)에 맞는 신고 목록. 목록은 화면 끝에서 다음 페이지를 받는다 */
export function useReportListScreen() {
  const { tab } = useReportTabQuery();
  const list = useAdminReportListQuery(tab);
  return { ...list, retry: () => void list.query.refetch() };
}
