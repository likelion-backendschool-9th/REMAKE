// 신고 관리 API 65(목록)·66(상세)·67(처리). 목록·상세 화면이 같이 쓴다(blueprint §5 queryKey 위치).
// 응답을 화면 모양(_lib/reports.ts)으로 바꾼다. 서버에 없는 값은 만들지 않는다: 재료 부족 표시, 조리 팁, 운영자 이름.

import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { api, isApiError, unwrap } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";
import { formatCookingTime, formatMonthDay, formatServings } from "@/lib/format";
import { formatUnitAmount } from "@/lib/ingredients";

import {
  type HandledInfo,
  type HandledReportItem,
  type PendingReportItem,
  type ReportAction,
  type ReportDetail,
  type ReportTab,
  type SanctionLevel,
} from "./reports";

type AdminReportList = components["schemas"]["AdminReportList"];
type AdminReportItem = components["schemas"]["AdminReportItem"];
type AdminReportDetail = components["schemas"]["AdminReportDetail"];
type ReasonCode = components["schemas"]["AdminReportReasonCount"]["reason"];
type SanctionSummary = components["schemas"]["AdminReportSanctionSummary"];
type SanctionEnd = components["schemas"]["AdminReportSanctionEnd"];
type ListStatus = "PENDING" | "DONE";

const LIST_PAGE_SIZE = 20;

export const adminReportKeys = {
  all: ["admin", "reports"] as const,
  lists: () => ["admin", "reports", "list"] as const,
  list: (status: ListStatus) => ["admin", "reports", "list", status] as const,
  detail: (sharedRecipeId: number | null) =>
    ["admin", "reports", "detail", sharedRecipeId] as const,
};

/** 처리 대기·처리 완료 목록(API 65). 탭이 바뀌면 그 상태의 첫 페이지부터 받는다 */
export function useAdminReportListQuery(tab: ReportTab) {
  const status: ListStatus = tab === "pending" ? "PENDING" : "DONE";
  const query = useInfiniteQuery({
    queryKey: adminReportKeys.list(status),
    initialPageParam: 0,
    queryFn: async ({ pageParam }): Promise<AdminReportList> =>
      unwrap(
        await api.GET("/api/v1/admin/reports", {
          params: { query: { status, page: pageParam, size: LIST_PAGE_SIZE } },
        }),
      ),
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

/** 글 하나의 신고 상세(API 66). 글 번호가 없으면(잘못된 주소) 요청하지 않는다 */
export function useAdminReportDetailQuery(sharedRecipeId: number | null) {
  return useQuery({
    queryKey: adminReportKeys.detail(sharedRecipeId),
    enabled: sharedRecipeId !== null,
    queryFn: async (): Promise<ReportDetail> =>
      toReportDetail(
        unwrap(
          await api.GET("/api/v1/admin/reports/{sharedRecipeId}", {
            params: { path: { sharedRecipeId: sharedRecipeId ?? 0 } },
          }),
        ),
      ),
  });
}

/**
 * 글의 대기 신고를 처리한다(API 67). 성공하면 목록·상세·대시보드의 미처리 건수를 새로 받는다.
 * 이미 처리된 글(409)이면 화면이 목록·상세를 다시 받도록 목록 캐시를 갱신한다.
 */
export function useHandleAdminReportMutation(sharedRecipeId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (result: ReportAction) =>
      unwrap(
        await api.PATCH("/api/v1/admin/reports/{sharedRecipeId}", {
          params: { path: { sharedRecipeId } },
          body: { result },
        }),
      ),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: adminReportKeys.all });
      void queryClient.invalidateQueries({ queryKey: ["admin", "dashboard"] });
    },
    onError: (error) => {
      if (isApiError(error) && error.code === "REPORT_ALREADY_HANDLED") {
        void queryClient.invalidateQueries({ queryKey: adminReportKeys.all });
      }
    },
  });
}

const REASON_LABEL: Record<ReasonCode, string> = {
  OFFENSIVE_IMAGE: "불쾌한 이미지",
  AD_TITLE: "광고성 제목",
  DANGEROUS_RECIPE: "위험한 조리법",
  OTHER: "기타",
};

const SANCTION_TYPE_LABEL = {
  SHARE_BAN: "공유 정지",
  ACCOUNT_BAN: "계정 정지",
} as const;

/** "2026-11-24T14:12:00" → "11월 24일 14:12". 서버 시각은 KST 로컬 시각이라 시간대를 바꾸지 않고 자른다 */
function formatDateTime(value: string): string {
  const [date, time = ""] = value.split("T");
  return `${formatMonthDay(date)} ${time.slice(0, 5)}`;
}

/** 목록의 적용 제재: "1차 · 7일 공유 정지". 영구(days 없음)는 "영구 계정 정지" */
function formatSanctionSummary(sanction: SanctionSummary): string {
  const period = sanction.days ? `${sanction.days}일` : "영구";
  return `${sanction.level}차 · ${period} ${SANCTION_TYPE_LABEL[sanction.type]}`;
}

/** 현재 제재: "2차 · 12월 24일까지 공유 정지". 종료 시각이 없으면 영구 */
function formatSanctionEnd(sanction: SanctionEnd): string {
  const until = sanction.endsAt ? `${formatMonthDay(sanction.endsAt)}까지` : "영구";
  return `${sanction.level}차 · ${until} ${SANCTION_TYPE_LABEL[sanction.type]}`;
}

function toPendingItem(item: AdminReportItem): PendingReportItem {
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

function toDoneItem(item: AdminReportItem): HandledReportItem {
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

function toHandledInfo(handled: NonNullable<AdminReportDetail["handled"]>): HandledInfo {
  return {
    result: handled.result,
    handledAt: formatDateTime(handled.handledAt),
    operator: `운영자 #${handled.handledBy}`,
    appliedLevel: (handled.sanction?.level ?? null) as SanctionLevel | null,
  };
}

function toReportDetail(data: AdminReportDetail): ReportDetail {
  const { sharedRecipe, author, nextSanction } = data;
  const { recipe } = sharedRecipe;
  return {
    sharedRecipeId: sharedRecipe.id,
    title: sharedRecipe.title,
    sharedAt: formatMonthDay(sharedRecipe.createdAt),
    saveCount: sharedRecipe.saveCount,
    recipe: {
      imageUrl: sharedRecipe.imageUrl || null,
      servings: formatServings(recipe.servings),
      cookingTime: formatCookingTime(recipe.time),
      // 재료 부족(missing)은 사용자 냉장고 기준이라 운영자 화면에서는 표시하지 않는다
      ingredients: recipe.ingredients.map((ingredient) => ({
        name: ingredient.name,
        amount: formatUnitAmount(ingredient.amount, ingredient.unit),
        missing: false,
      })),
      steps: recipe.steps,
      // 조리 팁은 서버 응답에 없어 빈 목록이다(화면은 팁 칸을 그리지 않는다)
      tips: [],
    },
    reports: data.reports.map((entry) => ({
      reportedAt: formatDateTime(entry.reportedAt),
      reason: REASON_LABEL[entry.reason],
      reporterId: entry.reporterId,
    })),
    author: {
      userId: author.userId,
      violationCount: author.violationCount,
      currentSanction: author.currentSanction ? formatSanctionEnd(author.currentSanction) : "없음",
    },
    nextSanctionLevel: nextSanction ? (nextSanction.level as SanctionLevel) : null,
    // 처리 대기 신고가 새로 생기면 status는 PENDING이므로 지난 처리 결과는 보이지 않는다
    handled: data.status === "DONE" && data.handled ? toHandledInfo(data.handled) : null,
  };
}
