// 신고 관리 API 65(목록)·66(상세)·67(처리)의 쿼리 키와 목록·상세가 같이 쓰는 표시 변환(blueprint §5 queryKey 위치).
// 요청 함수와 응답 변환은 목록(ReportListScreen)·상세(ReportDetailScreen) 컴포넌트 폴더의 api.ts에 있다.
// 서버에 없는 값은 만들지 않는다: 재료 부족 표시, 조리 팁, 운영자 이름.

import type { components } from "@/api/schema";
import { formatMonthDay } from "@/lib/format";

type ReasonCode = components["schemas"]["AdminReportReasonCount"]["reason"];
export type ListStatus = "PENDING" | "DONE";

export const adminReportKeys = {
  all: ["admin", "reports"] as const,
  lists: () => ["admin", "reports", "list"] as const,
  list: (status: ListStatus) => ["admin", "reports", "list", status] as const,
  detail: (sharedRecipeId: number | null) =>
    ["admin", "reports", "detail", sharedRecipeId] as const,
};

export const REASON_LABEL: Record<ReasonCode, string> = {
  OFFENSIVE_IMAGE: "불쾌한 이미지",
  AD_TITLE: "광고성 제목",
  DANGEROUS_RECIPE: "위험한 조리법",
  OTHER: "기타",
};

export const SANCTION_TYPE_LABEL = {
  SHARE_BAN: "공유 정지",
  ACCOUNT_BAN: "계정 정지",
} as const;

/** "2026-11-24T14:12:00" → "11월 24일 14:12". 서버 시각은 KST 로컬 시각이라 시간대를 바꾸지 않고 자른다 */
export function formatDateTime(value: string): string {
  const [date, time = ""] = value.split("T");
  return `${formatMonthDay(date)} ${time.slice(0, 5)}`;
}
