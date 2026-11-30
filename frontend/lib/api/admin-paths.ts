// 운영 모니터링 API 61~64. schema.d.ts는 pnpm gen:api가 백엔드 OpenAPI로 다시 만들기 전까지
// 이 경로가 생성 파일에 없다. 서버를 띄운 뒤 gen:api를 돌리면 이 파일을 지우고 client.ts의 교차를 빼면 된다.

export interface AdminPaths {
  "/api/v1/admin/dashboard": {
    parameters: {
      query?: never;
      header?: never;
      path?: never;
      cookie?: never;
    };
    get: {
      parameters: {
        query?: {
          period?: "TODAY" | "LAST_7_DAYS" | "LAST_30_DAYS";
          excludeSeed?: boolean;
        };
        header?: never;
        path?: never;
        cookie?: never;
      };
      requestBody?: never;
      responses: {
        200: {
          headers: { [name: string]: unknown };
          content: { "*/*": AdminDashboard };
        };
      };
    };
    put?: never;
    post?: never;
    delete?: never;
    options?: never;
    head?: never;
    patch?: never;
    trace?: never;
  };
  "/api/v1/admin/funnels": {
    parameters: {
      query?: never;
      header?: never;
      path?: never;
      cookie?: never;
    };
    get: {
      parameters: {
        query?: {
          period?: "TODAY" | "LAST_7_DAYS" | "LAST_30_DAYS";
          excludeSeed?: boolean;
        };
        header?: never;
        path?: never;
        cookie?: never;
      };
      requestBody?: never;
      responses: {
        200: {
          headers: { [name: string]: unknown };
          content: { "*/*": AdminFunnels };
        };
      };
    };
    put?: never;
    post?: never;
    delete?: never;
    options?: never;
    head?: never;
    patch?: never;
    trace?: never;
  };
  "/api/v1/admin/metrics/{tab}": {
    parameters: {
      query?: never;
      header?: never;
      path?: never;
      cookie?: never;
    };
    get: {
      parameters: {
        query?: {
          period?: "TODAY" | "LAST_7_DAYS" | "LAST_30_DAYS";
          excludeSeed?: boolean;
        };
        header?: never;
        path: { tab: string };
        cookie?: never;
      };
      requestBody?: never;
      responses: {
        200: {
          headers: { [name: string]: unknown };
          content: { "*/*": AdminMetrics };
        };
      };
    };
    put?: never;
    post?: never;
    delete?: never;
    options?: never;
    head?: never;
    patch?: never;
    trace?: never;
  };
  "/api/v1/admin/events": {
    parameters: {
      query?: never;
      header?: never;
      path?: never;
      cookie?: never;
    };
    get: {
      parameters: {
        query?: {
          name?: string;
          userId?: number;
          source?: "CLIENT" | "SERVER";
          excludeSeed?: boolean;
          page?: number;
          size?: number;
        };
        header?: never;
        path?: never;
        cookie?: never;
      };
      requestBody?: never;
      responses: {
        200: {
          headers: { [name: string]: unknown };
          content: { "*/*": AdminEventPage };
        };
      };
    };
    put?: never;
    post?: never;
    delete?: never;
    options?: never;
    head?: never;
    patch?: never;
    trace?: never;
  };
}

type Rate = number | null;

type AdminMetricCard = {
  metricId: string;
  name: string;
  value: Rate;
  target: Rate;
  achieved: boolean | null;
};

type AdminDashboard = {
  northStar: {
    rate: Rate;
    diffFromLastWeek: Rate;
    weekly: { weekStart: string; rate: Rate }[];
  };
  pendingReportCount: number;
  discardedAmount: { amount: number | null; noPriceCount: number };
  kpis: AdminMetricCard[];
  anomalies: { metric: string; recentValue: Rate; usualValue: Rate; message: string }[];
};

type AdminFunnels = {
  core: AdminFunnelStep[];
  receipt: AdminFunnelStep[];
};

type AdminFunnelStep = {
  step: number;
  eventName: string;
  userCount: number;
  rateFromPrev: Rate;
  dropHigh: boolean;
};

type AdminMetrics = {
  cards: AdminMetricCard[];
  tables: { key: string; rows: Record<string, unknown>[] }[];
  daily: { date: string; value: number | null }[];
};

type AdminEventPage = {
  content: {
    id: number;
    occurredAt: string;
    eventName: string;
    userId: number | null;
    screen: string | null;
    source: "CLIENT" | "SERVER";
    sessionId: string | null;
    platform: string | null;
    appVersion: string | null;
    isSeed: boolean;
    properties: Record<string, unknown> | null;
  }[];
  page: number;
  size: number;
  totalElements: number;
  hasNext: boolean;
};
