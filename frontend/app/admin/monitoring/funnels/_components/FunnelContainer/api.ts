import { api, unwrap } from "@/api/client";

import type { AdminPeriod } from "../../../../_lib/period";
import { percentPoints, type Rate } from "../../../_api/monitoring";
import type { FunnelData } from "../../_lib/funnel";

type FunnelStepResponse = {
  step: number;
  eventName: string;
  userCount: number;
  rateFromPrev: Rate;
  dropHigh: boolean;
};

const FUNNEL_LABELS: Record<string, string> = {
  login_succeeded: "로그인 성공",
  signup_completed: "가입 완료",
  onboarding_completed: "온보딩 완료",
  ingredient_added: "재료 등록",
  recipe_generated: "레시피 생성",
  cook_completed: "요리 완료",
  receipt_scan_started: "영수증 스캔 시작",
  receipt_saved: "영수증 저장",
};

/** 퍼널(API 63): 핵심 흐름과 영수증 경로의 단계별 사용자 수 */
export async function fetchAdminFunnels(
  period: AdminPeriod,
  excludeSeed: boolean,
): Promise<FunnelData> {
  const data = unwrap(
    await api.GET("/api/v1/admin/funnels", { params: { query: { period, excludeSeed } } }),
  );
  return {
    core: data.core.map(toFunnelStep),
    receipt: data.receipt.map(toFunnelStep),
  };
}

function toFunnelStep(step: FunnelStepResponse): FunnelData["core"][number] {
  return {
    label: FUNNEL_LABELS[step.eventName] ?? step.eventName,
    eventName: step.eventName,
    users: step.userCount,
    conversionRate: percentPoints(step.rateFromPrev),
    isLargeDrop: step.dropHigh,
  };
}
