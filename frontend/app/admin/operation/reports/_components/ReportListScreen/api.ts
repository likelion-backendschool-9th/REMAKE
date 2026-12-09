import { api, unwrap } from "@/api/client";
import type { components } from "@/api/schema";

import {
  formatDateTime,
  type ListStatus,
  REASON_LABEL,
  SANCTION_TYPE_LABEL,
} from "../../_api/reports";
import type { HandledReportItem, PendingReportItem } from "../../_lib/reports";

export type AdminReportList = components["schemas"]["AdminReportList"];
type AdminReportItem = components["schemas"]["AdminReportItem"];
type SanctionSummary = components["schemas"]["AdminReportSanctionSummary"];

const LIST_PAGE_SIZE = 20;

/** 처리 대기·처리 완료 목록 한 페이지(API 65) */
export async function fetchAdminReportPage(
  status: ListStatus,
  page: number,
): Promise<AdminReportList> {
  return unwrap(
    await api.GET("/api/v1/admin/reports", {
      params: { query: { status, page, size: LIST_PAGE_SIZE } },
    }),
  );
}

/** 목록의 적용 제재: "1차 · 7일 공유 정지". 영구(days 없음)는 "영구 계정 정지" */
function formatSanctionSummary(sanction: SanctionSummary): string {
  const period = sanction.days ? `${sanction.days}일` : "영구";
  return `${sanction.level}차 · ${period} ${SANCTION_TYPE_LABEL[sanction.type]}`;
}

export function toPendingItem(item: AdminReportItem): PendingReportItem {
  return {
    sharedRecipeId: item.sharedRecipeId,
    title: item.title,
    imageUrl: item.imageUrl ?? null,
    reportCount: item.reportCount,
    reasons: item.reasonCounts.map((reason) => ({
      label: REASON_LABEL[reason.reason],
      count: reason.count,
    })),
    latestReportedAt: formatDateTime(item.lastReportedAt),
    authorViolationCount: item.authorViolationCount,
  };
}

export function toDoneItem(item: AdminReportItem): HandledReportItem {
  return {
    sharedRecipeId: item.sharedRecipeId,
    title: item.title,
    imageUrl: item.imageUrl ?? null,
    reportCount: item.reportCount,
    result: item.result,
    appliedSanction: item.sanction ? formatSanctionSummary(item.sanction) : null,
    handledAt: formatDateTime(item.handledAt),
    operator: `운영자 #${item.handledBy}`,
  };
}
