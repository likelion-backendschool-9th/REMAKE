// 운영 모니터링 API 61~64. 화면 컴포넌트는 미리보기용 값 모양을 그대로 쓰고, 여기서 서버 응답을 그 모양으로 바꾼다.

import { useInfiniteQuery, useQuery } from "@tanstack/react-query";

import { api, unwrap } from "@/lib/api/client";
import { formatMonthDay, formatNumber } from "@/lib/format";

import type { MetricsTab } from "../../_lib/admin-menu";
import type { AdminPeriod } from "../../_lib/period";
import type { DashboardData } from "../dashboard/_lib/dashboard";
import type { EventLogItem, EventSource } from "../events/_lib/event-log";
import type { FunnelData } from "../funnels/_lib/funnel";
import type {
  MetricCardData,
  MetricColumn,
  MetricsTabData,
  MetricTableData,
} from "../metrics/_lib/metrics";

type Rate = number | null;

type MetricCard = {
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
  kpis: MetricCard[];
  anomalies: { metric: string; recentValue: Rate; usualValue: Rate; message: string }[];
};

type FunnelStepResponse = {
  step: number;
  eventName: string;
  userCount: number;
  rateFromPrev: Rate;
  dropHigh: boolean;
};

type MetricsResponse = {
  cards: MetricCard[];
  tables: { key: string; rows: Record<string, unknown>[] }[];
  daily: { date: string; value: number | null }[];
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

const LOWER_IS_BETTER = new Set(["M04", "M05", "M20"]);

const COUNT_CARD_NAMES = new Set(["주간 활성 사용자", "AI·OCR 호출 수", "주간 보상 지급 수"]);

const ANOMALY_TAB: Record<string, MetricsTab> = {
  ocrFailRate: "registration",
  reportCount: "shared",
};

const DAILY_COPY: Record<MetricsTab, { title: string; meta: string }> = {
  registration: { title: "일별 영수증 등록 수", meta: "receipt_saved" },
  consumption: { title: "일별 폐기 금액", meta: "M18" },
  ai: { title: "일별 AI·OCR 호출", meta: "성공+실패" },
  "meal-plan-cart": { title: "일별 냉장고 이동", meta: "cart_moved_to_fridge" },
  shared: { title: "일별 공유 글", meta: "shared_recipe_published" },
  retention: { title: "일별 앱 실행 사용자", meta: "app_opened" },
  cost: { title: "일별 AI·OCR 호출", meta: "성공+실패" },
  error: { title: "일별 오류 노출", meta: "error_shown" },
};

const TABLE_COPY: Record<
  string,
  { title: string; meta?: string; note?: string; columns: MetricColumn[] }
> = {
  scanResults: {
    title: "영수증 스캔 결과",
    meta: "M03 · error_code별",
    note: "식재료 없음·6개월 지남·이미 등록한 영수증은 OCR 품질과 따로 세요.",
    columns: [
      { key: "errorCode", label: "error_code" },
      { key: "count", label: "건수", align: "right", width: "5rem" },
      { key: "ratio", label: "비율", align: "right", width: "5rem" },
    ],
  },
  byCategory: {
    title: "분류별 사용·폐기",
    meta: "M00",
    columns: [
      { key: "categoryCode", label: "분류" },
      { key: "used", label: "사용", align: "right" },
      { key: "discarded", label: "폐기", align: "right" },
      { key: "expired", label: "기한 지남", align: "right" },
      { key: "rate", label: "사용률", align: "right" },
    ],
  },
  byKind: {
    title: "종류별 호출",
    meta: "M09·M16",
    columns: [
      { key: "kind", label: "종류" },
      { key: "success", label: "성공", align: "right" },
      { key: "failure", label: "실패", align: "right" },
      { key: "attempts", label: "시도", align: "right" },
      { key: "successRate", label: "성공률", align: "right" },
      { key: "noIngredientFailures", label: "재료 부족", align: "right" },
      { key: "callingUsers", label: "호출 사용자", align: "right" },
    ],
  },
  latency: {
    title: "응답 시간",
    meta: "M10 · ms",
    columns: [
      { key: "kind", label: "종류" },
      { key: "samples", label: "건수", align: "right" },
      { key: "p50Ms", label: "p50", align: "right" },
      { key: "p95Ms", label: "p95", align: "right" },
    ],
  },
  byMealPurpose: {
    title: "목적별 식단표 생성",
    columns: [
      { key: "mealPurpose", label: "목적" },
      { key: "generated", label: "생성", align: "right" },
    ],
  },
  slotActions: {
    title: "식단 칸 동작",
    columns: [
      { key: "eventName", label: "이벤트" },
      { key: "count", label: "건수", align: "right" },
    ],
  },
  topViewed: {
    title: "이번 주 저장 수 상위",
    meta: "저장 이벤트 수. 취소 후 다시 저장하면 다시 센다",
    columns: [
      { key: "sharedRecipeId", label: "글 번호" },
      { key: "saves", label: "저장", align: "right" },
      { key: "views", label: "조회", align: "right" },
      { key: "reports", label: "신고", align: "right" },
    ],
  },
  cohorts: {
    title: "가입 주차별 리텐션",
    meta: "M15",
    columns: [
      { key: "weekStart", label: "주 시작" },
      { key: "users", label: "가입", align: "right" },
      { key: "d1", label: "D1", align: "right" },
      { key: "d7", label: "D7", align: "right" },
      { key: "d14", label: "D14", align: "right" },
    ],
  },
  weeklyWau: {
    title: "주간 활성 사용자",
    meta: "app_opened",
    columns: [
      { key: "weekStart", label: "주 시작" },
      { key: "wau", label: "WAU", align: "right" },
    ],
  },
  mostFrequent: {
    title: "가장 많은 오류",
    meta: "M20",
    columns: [
      { key: "errorCode", label: "error_code" },
      { key: "errorCount", label: "건수", align: "right" },
      { key: "screenName", label: "화면" },
      { key: "screenCount", label: "화면 건수", align: "right" },
    ],
  },
  byErrorAndScreen: {
    title: "오류 × 화면",
    meta: "M20",
    columns: [
      { key: "errorCode", label: "error_code" },
      { key: "screenName", label: "화면" },
      { key: "errorCount", label: "오류", align: "right" },
      { key: "screenViewed", label: "화면 조회", align: "right" },
      { key: "exposureRate", label: "노출률", align: "right" },
    ],
  },
};

const RATE_KEYS = new Set(["ratio", "rate", "successRate", "d1", "d7", "d14", "exposureRate"]);

export function useAdminDashboardQuery(
  period: AdminPeriod,
  excludeSeed: boolean,
  enabled: boolean,
) {
  return useQuery({
    queryKey: ["admin", "dashboard", period, excludeSeed],
    enabled,
    queryFn: async (): Promise<DashboardData> => {
      const data = unwrap(
        await api.GET("/api/v1/admin/dashboard", { params: { query: { period, excludeSeed } } }),
      );
      return toDashboard(data);
    },
  });
}

export function useAdminFunnelsQuery(period: AdminPeriod, excludeSeed: boolean, enabled: boolean) {
  return useQuery({
    queryKey: ["admin", "funnels", period, excludeSeed],
    enabled,
    queryFn: async (): Promise<FunnelData> => {
      const data = unwrap(
        await api.GET("/api/v1/admin/funnels", { params: { query: { period, excludeSeed } } }),
      );
      return {
        core: data.core.map(toFunnelStep),
        receipt: data.receipt.map(toFunnelStep),
      };
    },
  });
}

export function useAdminMetricsQuery(
  tab: MetricsTab,
  period: AdminPeriod,
  excludeSeed: boolean,
  enabled: boolean,
) {
  return useQuery({
    queryKey: ["admin", "metrics", tab, period, excludeSeed],
    enabled,
    queryFn: async (): Promise<MetricsTabData> => {
      const data = unwrap(
        await api.GET("/api/v1/admin/metrics/{tab}", {
          params: { path: { tab }, query: { period, excludeSeed } },
        }),
      );
      return toMetrics(tab, data);
    },
  });
}

export function useAdminEventsQuery(input: {
  name: string;
  userId: string;
  sources: EventSource[];
  excludeSeed: boolean;
  enabled: boolean;
}) {
  const source = input.sources.length === 1 ? input.sources[0] : undefined;
  const userId = input.userId === "" ? undefined : Number(input.userId);
  return useInfiniteQuery({
    queryKey: ["admin", "events", input.name, userId ?? "", source ?? "ALL", input.excludeSeed],
    enabled:
      input.enabled &&
      input.sources.length > 0 &&
      (userId === undefined || Number.isInteger(userId)),
    initialPageParam: 0,
    queryFn: async ({ pageParam }) => {
      const data = unwrap(
        await api.GET("/api/v1/admin/events", {
          params: {
            query: {
              name: input.name.trim() || undefined,
              userId,
              source,
              excludeSeed: input.excludeSeed,
              page: pageParam,
              size: 20,
            },
          },
        }),
      );
      return { items: data.content.map(toEvent), page: data.page, hasNext: data.hasNext };
    },
    getNextPageParam: (last) => (last.hasNext ? last.page + 1 : undefined),
  });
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
        label: formatMonthDay(week.weekStart),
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

function toFunnelStep(step: FunnelStepResponse): FunnelData["core"][number] {
  return {
    label: FUNNEL_LABELS[step.eventName] ?? step.eventName,
    eventName: step.eventName,
    users: step.userCount,
    conversionRate: percentPoints(step.rateFromPrev),
    isLargeDrop: step.dropHigh,
  };
}

function toMetrics(tab: MetricsTab, data: MetricsResponse): MetricsTabData {
  const daily = DAILY_COPY[tab];
  return {
    cards: data.cards.map(toMetricCard),
    tables: data.tables.map(toTable),
    daily: {
      title: daily.title,
      meta: daily.meta,
      "aria-label": daily.title,
      items: data.daily.map((point) => ({
        label: formatMonthDay(point.date),
        value: point.value ?? 0,
      })),
    },
  };
}

function toMetricCard(card: MetricCard): MetricCardData {
  return {
    code: card.metricId,
    name: card.name,
    value: formatCardValue(card),
    caption: goalText(card.metricId, card.name, card.target),
    status:
      card.value === null
        ? null
        : card.target === null
          ? "trend"
          : card.achieved
            ? "achieved"
            : "missed",
  };
}

function toTable(table: MetricsResponse["tables"][number]): MetricTableData {
  const copy = TABLE_COPY[table.key] ?? {
    title: table.key,
    columns: Object.keys(table.rows[0] ?? {}).map((key) => ({ key, label: key })),
  };
  return {
    key: table.key,
    title: copy.title,
    meta: copy.meta,
    note: copy.note,
    columns:
      table.rows.length === 0
        ? copy.columns
        : copy.columns.filter((column) => table.rows.some((row) => column.key in row)),
    rows: table.rows.map((row) => {
      const cells: MetricTableData["rows"][number] = {};
      for (const column of copy.columns) {
        if (!(column.key in row)) continue;
        cells[column.key] = formatCell(column.key, row[column.key]);
      }
      return cells;
    }),
  };
}

function toEvent(item: {
  id: number;
  occurredAt: string;
  eventName: string;
  userId: number | null;
  screen: string | null;
  source: string;
  sessionId: string | null;
  platform: string | null;
  appVersion: string | null;
  isSeed: boolean;
  properties: { [key: string]: unknown } | null;
}): EventLogItem {
  return {
    id: item.id,
    eventName: item.eventName,
    eventCode: "",
    eventDescription: item.eventName,
    userId: item.userId,
    sessionId: item.sessionId ?? "",
    source: item.source === "CLIENT" ? "CLIENT" : "SERVER",
    occurredAt: item.occurredAt,
    screen: item.screen ?? "",
    platform: item.platform ?? "",
    appVersion: item.appVersion ?? "",
    isSeed: item.isSeed,
    properties: propertiesOf(item.properties),
  };
}

function propertiesOf(properties: Record<string, unknown> | null): EventLogItem["properties"] {
  const result: EventLogItem["properties"] = {};
  for (const [key, value] of Object.entries(properties ?? {})) {
    if (typeof value === "string" || typeof value === "number" || typeof value === "boolean") {
      result[key] = value;
    } else if (value !== null && value !== undefined) {
      result[key] = JSON.stringify(value);
    }
  }
  return result;
}

function formatCardValue(card: MetricCard): string | null {
  if (card.value === null) return null;
  if (COUNT_CARD_NAMES.has(card.name)) {
    const unit = card.name === "주간 활성 사용자" ? "명" : "건";
    return `${formatNumber(card.value)}${unit}`;
  }
  return formatRate(card.value);
}

function formatCell(key: string, value: unknown): string {
  if (value === null || value === undefined || value === "") return "-";
  if (RATE_KEYS.has(key)) {
    const rate = asNumber(value);
    return rate === null ? String(value) : formatRate(rate);
  }
  if (typeof value === "number") return formatNumber(value);
  return String(value);
}

function goalText(metricId: string, name: string, target: Rate): string {
  if (target === null) return "추세";
  const percent = Math.round(target * 100);
  const lower = LOWER_IS_BETTER.has(metricId) || name.includes("신고");
  return lower ? `목표 ${percent}% 이하` : `목표 ${percent}% 이상`;
}

function percentPoints(rate: Rate): number | null {
  if (rate === null) return null;
  return Math.round(rate * 1000) / 10;
}

function formatRate(rate: number): string {
  const percent = Math.round(rate * 1000) / 10;
  return `${percent}%`;
}

function asNumber(value: unknown): number | null {
  if (typeof value === "number" && Number.isFinite(value)) return value;
  if (typeof value === "string" && value.trim() !== "" && Number.isFinite(Number(value)))
    return Number(value);
  return null;
}
