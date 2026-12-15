// 운영 모니터링 API 61~64의 쿼리 키와 여러 화면이 같이 쓰는 응답 변환. 화면 컴포넌트는 미리보기용 값 모양을 그대로 쓰고, 서버 응답을 그 모양으로 바꾼다.
// 대시보드(API 61)는 AdminGate(대기 신고 수)와 대시보드 화면이 같이 써서 요청 함수를 여기 두고, 훅은 ../_hooks/useAdminDashboardQuery.ts에 있다.
// 퍼널·지표·이벤트 로그 요청은 각 화면 컴포넌트 폴더의 api.ts에 있다.

import { api, unwrap } from "@/api/client";
import { dayjs } from "@/lib/dayjs";

import type { MetricsTab } from "../../_lib/admin-menu";
import type { AdminPeriod } from "../../_lib/period";
import type { DashboardData } from "../dashboard/_lib/dashboard";
import type { EventSource } from "../events/_lib/event-log";

export type Rate = number | null;

export type MetricCardResponse = {
  metricId: string;
  name: string;
  value: Rate;
  target: Rate;
  achieved: boolean | null;
};

type DashboardResponse = {
  northStar: {
    rate: Rate;
    diffFromLastWeek: Rate;
    weekly: { weekStart: string; rate: Rate }[];
  };
  pendingReportCount: number;
  discardedAmount: { amount: number | null; noPriceCount: number };
  kpis: MetricCardResponse[];
  anomalies: { metric: string; recentValue: Rate; usualValue: Rate; message: string }[];
};

const LOWER_IS_BETTER = new Set(["M04", "M05", "M20"]);

const ANOMALY_TAB: Record<string, MetricsTab> = {
  ocrFailRate: "registration",
  reportCount: "shared",
};

export const adminMonitoringKeys = {
  dashboard: (period: AdminPeriod, excludeSeed: boolean) =>
    ["admin", "dashboard", period, excludeSeed] as const,
  funnels: (period: AdminPeriod, excludeSeed: boolean) =>
    ["admin", "funnels", period, excludeSeed] as const,
  metrics: (tab: MetricsTab, period: AdminPeriod, excludeSeed: boolean) =>
    ["admin", "metrics", tab, period, excludeSeed] as const,
  events: (name: string, userId: number | "", source: EventSource | "ALL", excludeSeed: boolean) =>
    ["admin", "events", name, userId, source, excludeSeed] as const,
};

/** 대시보드 지표(API 61) */
export async function fetchAdminDashboard(
  period: AdminPeriod,
  excludeSeed: boolean,
): Promise<DashboardData> {
  const data = unwrap(
    await api.GET("/api/v1/admin/dashboard", { params: { query: { period, excludeSeed } } }),
  );
  return toDashboard(data);
}

function toDashboard(data: DashboardResponse): DashboardData {
  const kpis = data.kpis.map((kpi) => ({
    code: kpi.metricId,
    name: kpi.name,
    value: percentPoints(kpi.value),
    goal: goalText(kpi.metricId, kpi.name, kpi.target),
    status:
      kpi.achieved === null ? null : kpi.achieved ? ("achieved" as const) : ("missed" as const),
  }));
  const [first, second] = data.anomalies;
  const discarded = Number(data.discardedAmount.amount ?? 0);
  // D7(M15)은 고른 기간이 아니라 최근 30일이라, 그 값만 있어도 이 기간이 빈 것으로 본다.
  const isEmpty =
    data.northStar.rate === null &&
    data.kpis.every((kpi) => kpi.metricId === "M15" || kpi.value === null) &&
    data.pendingReportCount === 0 &&
    discarded === 0 &&
    data.discardedAmount.noPriceCount === 0;

  return {
    isEmpty,
    anomaly: first
      ? {
          message: first.message,
          detail: second?.message,
          metricsTab: ANOMALY_TAB[first.metric] ?? "error",
        }
      : null,
    northStar: {
      value: percentPoints(data.northStar.rate),
      deltaPoint: percentPoints(data.northStar.diffFromLastWeek),
      weekly: data.northStar.weekly.map((week) => ({
        label: chartDay(week.weekStart),
        value: percentPoints(week.rate) ?? 0,
      })),
    },
    pendingReportCount: data.pendingReportCount,
    discardedCost: {
      amount: data.discardedAmount.amount === null ? null : discarded,
      unpricedCount: data.discardedAmount.noPriceCount,
    },
    kpis,
  };
}

export function goalText(metricId: string, name: string, target: Rate): string {
  if (target === null) return "추세";
  const percent = Math.round(target * 100);
  const lower = LOWER_IS_BETTER.has(metricId) || name.includes("신고");
  return lower ? `목표 ${percent}% 이하` : `목표 ${percent}% 이상`;
}

/** 막대 아래 날짜(피그마 a1·a3): "2026-11-18" → "11/18". "11월 18일"은 막대 폭(28~32)보다 길어 옆 날짜와 붙는다 */
export function chartDay(date: string): string {
  return dayjs(date).format("M/D");
}

export function percentPoints(rate: Rate): number | null {
  if (rate === null) return null;
  return Math.round(rate * 1000) / 10;
}
