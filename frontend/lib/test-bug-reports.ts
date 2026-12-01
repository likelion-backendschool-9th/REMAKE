// 1·2차 테스트 중 화면에서 남긴 버그 신고. 이 기기에만 저장한다.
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
};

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
      ? parsed.filter(
          (item): item is TestBugReport =>
            typeof item === "object" &&
            item !== null &&
            typeof item.id === "string" &&
            typeof item.loginId === "string" &&
            typeof item.path === "string" &&
            isSeverity(item.severity) &&
            typeof item.message === "string" &&
            typeof item.createdAt === "string",
        )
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

export function addTestBugReport(report: Omit<TestBugReport, "id" | "createdAt">) {
  const next: TestBugReport = {
    ...report,
    id: crypto.randomUUID(),
    createdAt: new Date().toISOString(),
  };
  const reports = [next, ...read()];
  try {
    localStorage.setItem(KEY, JSON.stringify(reports));
    cachedRaw = localStorage.getItem(KEY);
    cachedReports = reports;
  } catch {
    return;
  }
  for (const listener of listeners) listener();
}

export function bugSeverityLabel(severity: BugSeverity) {
  return BUG_SEVERITIES.find((item) => item.id === severity)?.label ?? severity;
}
