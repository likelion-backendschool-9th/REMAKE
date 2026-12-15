import { api, unwrap } from "@/api/client";
import type { components } from "@/api/schema";
import { formatCookingTime, formatMonthDay, formatServings } from "@/lib/format";
import { formatUnitAmount } from "@/lib/ingredients";

import { formatDateTime, REASON_LABEL, SANCTION_TYPE_LABEL } from "../../../_api/reports";
import type { HandledInfo, ReportAction, ReportDetail, SanctionLevel } from "../../../_lib/reports";

type AdminReportDetail = components["schemas"]["AdminReportDetail"];
type SanctionEnd = components["schemas"]["AdminReportSanctionEnd"];

/** 글 하나의 신고 상세(API 66) */
export async function fetchAdminReportDetail(sharedRecipeId: number): Promise<ReportDetail> {
  return toReportDetail(
    unwrap(
      await api.GET("/api/v1/admin/reports/{sharedRecipeId}", {
        params: { path: { sharedRecipeId } },
      }),
    ),
  );
}

/** 글의 대기 신고를 처리한다(API 67) */
export async function handleAdminReport(sharedRecipeId: number, result: ReportAction) {
  return unwrap(
    await api.PATCH("/api/v1/admin/reports/{sharedRecipeId}", {
      params: { path: { sharedRecipeId } },
      body: { result },
    }),
  );
}

/** 현재 제재: "2차 · 12월 24일까지 공유 정지". 종료 시각이 없으면 영구 */
function formatSanctionEnd(sanction: SanctionEnd): string {
  const until = sanction.endsAt ? `${formatMonthDay(sanction.endsAt)}까지` : "영구";
  return `${sanction.level}차 · ${until} ${SANCTION_TYPE_LABEL[sanction.type]}`;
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
