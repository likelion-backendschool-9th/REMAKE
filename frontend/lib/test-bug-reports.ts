// 1·2차 테스트 중 화면에서 남긴 버그 신고의 이 기기 사본. 서버에도 저장하지만(#460) 실패해도 남도록 여기에 먼저 둔다.
// 직접 쓴 문장이라 이용 기록 이벤트에 넣지 않는다. 테스트가 끝나면 /test와 함께 지운다.

export const BUG_SEVERITIES = [
  { id: "critical", label: "앱을 못 쓰겠어요" },
  { id: "high", label: "이 기능을 못 끝냈어요" },
  { id: "medium", label: "되기는 하는데 이상해요" },
  { id: "low", label: "글자나 모양이 이상해요" },
] as const;

export type BugSeverity = (typeof BUG_SEVERITIES)[number]["id"];

export type TestBugReport = {
  id: string;
  loginId: string;
  path: string;
  severity: BugSeverity;
  message: string;
  createdAt: string;
  /** 서버에 저장됐는지(#460). 실패했거나 서버 저장 전(#454) 신고는 false라 진행자가 이 기기에서 옮겨 적는다 */
  sent: boolean;
};

/** 서버가 받는 페이지 주소 최대 길이. 넘으면 400이라 그 페이지에서 신고가 늘 실패하므로 잘라 보낸다 */
export const BUG_REPORT_PATH_MAX = 300;

const KEY = "remake.test.bug-reports";
const EMPTY_REPORTS: TestBugReport[] = [];
const listeners = new Set<() => void>();

let cachedRaw: string | null = null;
let cachedReports: TestBugReport[] = [];

function isSeverity(value: unknown): value is BugSeverity {
  return BUG_SEVERITIES.some((item) => item.id === value);
}

function read(): TestBugReport[] {
  let raw: string | null = null;
  try {
    raw = localStorage.getItem(KEY);
  } catch {
    return [];
  }
  if (raw === cachedRaw) return cachedReports;
  cachedRaw = raw;
  try {
    const parsed: unknown = raw ? JSON.parse(raw) : [];
    cachedReports = Array.isArray(parsed)
      ? parsed
          .filter(
            (item): item is Omit<TestBugReport, "sent"> & { sent?: unknown } =>
              typeof item === "object" &&
              item !== null &&
              typeof item.id === "string" &&
              typeof item.loginId === "string" &&
              typeof item.path === "string" &&
              isSeverity(item.severity) &&
              typeof item.message === "string" &&
              typeof item.createdAt === "string",
          )
          .map((item) => ({ ...item, sent: item.sent === true }))
      : [];
  } catch {
    cachedReports = [];
  }
  return cachedReports;
}

export function getTestBugReports(): TestBugReport[] {
  // 서버 스냅샷은 매번 새 배열이면 useSyncExternalStore가 렌더를 반복한다
  return typeof window === "undefined" ? EMPTY_REPORTS : read();
}

export function subscribeTestBugReports(listener: () => void) {
  listeners.add(listener);
  window.addEventListener("storage", listener);
  return () => {
    listeners.delete(listener);
    window.removeEventListener("storage", listener);
  };
}

function write(reports: TestBugReport[]) {
  try {
    localStorage.setItem(KEY, JSON.stringify(reports));
    cachedRaw = localStorage.getItem(KEY);
    cachedReports = reports;
  } catch {
    return;
  }
  for (const listener of listeners) listener();
}

/** 서버에 보내기 전에 이 기기에 먼저 남긴다(sent false). 남긴 신고의 id를 돌려준다 */
export function addTestBugReport(report: Omit<TestBugReport, "id" | "createdAt" | "sent">) {
  const next: TestBugReport = {
    ...report,
    id: crypto.randomUUID(),
    createdAt: new Date().toISOString(),
    sent: false,
  };
  write([next, ...read()]);
  return next.id;
}

/** 서버 저장에 성공한 신고를 표시한다 */
export function markTestBugReportSent(id: string) {
  const reports = read();
  if (!reports.some((report) => report.id === id && !report.sent)) return;
  write(reports.map((report) => (report.id === id ? { ...report, sent: true } : report)));
}

/** 화면에 보이는 주소: 도메인 + 경로(피그마 테스트 페이지). 서버와 이 기기에는 경로만 저장한다. 브라우저에서만 부른다 */
export function formatBugReportAddress(path: string) {
  return `${window.location.host}${path}`;
}

export function bugSeverityLabel(severity: BugSeverity) {
  return BUG_SEVERITIES.find((item) => item.id === severity)?.label ?? severity;
}
