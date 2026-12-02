// 1·2차 테스트 만족도 점수와 과제별 후기(API GET·PUT /api/v1/user/satisfaction-scores, #441). 테스트 계정만 쓴다.
// 회차(1·2차)는 서버가 날짜로 정하므로 요청에 넣지 않는다.

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { api, unwrap } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";

export type SatisfactionScoresData = components["schemas"]["SatisfactionScoreResponse"];

export const satisfactionScoreKeys = {
  all: ["satisfaction-scores"] as const,
};

/** 이번 회차에 저장한 점수. 저장한 질문만 들어 있다 */
export function useSatisfactionScoresQuery(options?: { enabled?: boolean }) {
  return useQuery({
    queryKey: satisfactionScoreKeys.all,
    queryFn: async (): Promise<SatisfactionScoresData> =>
      unwrap(await api.GET("/api/v1/user/satisfaction-scores")),
    enabled: options?.enabled ?? true,
    retry: false,
  });
}

/** 점수·후기 저장(한 회차에 한 번만, 이미 보냈으면 SATISFACTION_ALREADY_SUBMITTED. 비운 후기는 저장하지 않는다). 성공하면 저장된 값으로 조회 캐시를 바꾼다 */
export function useSaveSatisfactionScoresMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (input: {
      answers: { questionCode: string; score: number }[];
      reviews: { taskKey: string; content: string }[];
    }) => unwrap(await api.PUT("/api/v1/user/satisfaction-scores", { body: input })),
    onSuccess: (saved) => {
      queryClient.setQueryData(satisfactionScoreKeys.all, saved);
    },
  });
}
