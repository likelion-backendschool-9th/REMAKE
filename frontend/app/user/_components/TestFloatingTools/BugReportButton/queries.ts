// 1·2차 테스트 버그 신고 저장(API POST /api/v1/user/test-bug-reports, #460). 테스트 계정만 쓴다.
// 회차는 서버가 날짜로 정한다. 내용은 이용 기록 이벤트에 넣지 않는다.

import { useMutation } from "@tanstack/react-query";

import { api, unwrap } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";
import { markTestBugReportSent } from "@/lib/test-bug-reports";

type TestBugReportInput = components["schemas"]["TestBugReportCreateRequest"];

/** localId: 보내기 전에 이 기기에 남긴 신고의 id. 서버 저장에 성공하면 그 신고를 "보냄"으로 표시한다 */
type ReportTestBugVariables = { localId: string; body: TestBugReportInput };

export function useReportTestBugMutation() {
  return useMutation({
    mutationFn: async ({ body }: ReportTestBugVariables) =>
      unwrap(await api.POST("/api/v1/user/test-bug-reports", { body })),
    // mutate()의 콜백과 달리 요청 중에 버튼이 사라져도 불린다. 서버에 저장됐는데 기기에 "서버 저장 안 됨"으로 남지 않게 여기서 표시한다
    onSuccess: (_data, { localId }) => markTestBugReportSent(localId),
  });
}
