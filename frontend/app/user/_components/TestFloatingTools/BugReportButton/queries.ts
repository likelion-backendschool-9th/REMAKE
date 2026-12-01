// 1·2차 테스트 버그 신고 저장(API POST /api/v1/user/test-bug-reports, #460). 테스트 계정만 쓴다.
// 회차는 서버가 날짜로 정한다. 내용은 이용 기록 이벤트에 넣지 않는다.

import { useMutation } from "@tanstack/react-query";

import { api, unwrap } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";

type TestBugReportInput = components["schemas"]["TestBugReportCreateRequest"];

export function useReportTestBugMutation() {
  return useMutation({
    mutationFn: async (body: TestBugReportInput) =>
      unwrap(await api.POST("/api/v1/user/test-bug-reports", { body })),
  });
}
