import type { SatisfactionScoresData } from "@/lib/queries/satisfaction-scores";

/**
 * 이번 회차 평가를 이미 보냈는지. 서버(SATISFACTION_ALREADY_SUBMITTED)와 같게 점수나 후기가 하나라도 있으면 보낸 것으로 본다(#494).
 * 서버는 12개를 한 번에 받아야 저장하므로 보통은 12개가 다 있다. 기준을 서버와 맞춰 두어 입력 화면과 완료 안내 사이를 오가는 일이 없게 한다.
 */
export function hasSentRating(data: SatisfactionScoresData | undefined): boolean {
  return (data?.scores.length ?? 0) > 0 || (data?.reviews?.length ?? 0) > 0;
}
