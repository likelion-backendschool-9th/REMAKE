// 운영자 페이지(a0~a7) 화면 상태 목록. /dev/admin이 이 순서로 목록을 보이고, /dev/admin/[state]가 하나를 그린다.
// 상태를 더하면 여기에 한 줄 추가한다(blueprint §3.1 7번). 실제 라우트는 컨테이너 기본값(불러오는 중)을 쓰고, 마크업 확인용 값은 여기서만 넘긴다.
// 운영자 주소는 blueprint §4 "Admin screens". a0 상태는 각 운영자 화면 안 상태라 대시보드 주소로 적는다

import type { ReactNode } from "react";

import { AdminForbidden } from "../../../admin/_components/AdminForbidden/AdminForbidden";
import { AdminLayout } from "../../../admin/_components/AdminLayout/AdminLayout";
import { ADMIN_PATHS, type AdminMenuKey, type MetricsTab } from "../../../admin/_lib/admin-menu";
import { DashboardContainer } from "../../../admin/monitoring/dashboard/_components/DashboardContainer/DashboardContainer";
import {
  EMPTY_DASHBOARD,
  SAMPLE_ANOMALY,
  SAMPLE_DASHBOARD,
} from "../../../admin/monitoring/dashboard/_lib/dashboard";
import { EventLogContainer } from "../../../admin/monitoring/events/_components/EventLogContainer/EventLogContainer";
import { SAMPLE_EVENT_LOGS } from "../../../admin/monitoring/events/_lib/event-log";
import { FunnelContainer } from "../../../admin/monitoring/funnels/_components/FunnelContainer/FunnelContainer";
import { SAMPLE_FUNNEL } from "../../../admin/monitoring/funnels/_lib/funnel";
import { MetricsContainer } from "../../../admin/monitoring/metrics/_components/MetricsContainer/MetricsContainer";
import { METRICS_TABS } from "../../../admin/monitoring/metrics/_lib/metrics";
import { SAMPLE_METRICS } from "../../../admin/monitoring/metrics/_lib/samples";
import { ReportListContainer } from "../../../admin/operation/reports/_components/ReportListContainer/ReportListContainer";
import {
  SAMPLE_FOURTH_WARNING_DETAIL,
  SAMPLE_HANDLED_DETAIL,
  SAMPLE_HANDLED_REPORTS,
  SAMPLE_PENDING_COUNT,
  SAMPLE_PENDING_REPORTS,
  SAMPLE_REPORT_DETAIL,
} from "../../../admin/operation/reports/_lib/reports";
import { ReportDetailContainer } from "../../../admin/operation/reports/[sharedRecipeId]/_components/ReportDetailContainer/ReportDetailContainer";
import { UserManagementContainer } from "../../../admin/operation/users/_components/UserManagementContainer/UserManagementContainer";
import { WeeklyRewardsContainer } from "../../../admin/operation/weekly-rewards/_components/WeeklyRewardsContainer/WeeklyRewardsContainer";
import type { PreviewState } from "../../_lib/preview";
import { EMPTY_REWARDS, FEWER_REWARDS, SAMPLE_REWARDS, SAMPLE_USERS } from "./operation-samples";

/** 미리보기 주소(/dev/admin/...)로는 지금 메뉴를 알 수 없어 넘긴다. 피그마처럼 "신고 관리" 옆에 처리 대기 건수를 보이고, 0건이면 배지를 보이지 않는다 */
function withLayout(
  activeMenu: AdminMenuKey,
  content: ReactNode,
  pendingReportCount: number = SAMPLE_DASHBOARD.pendingReportCount,
) {
  return (
    <AdminLayout
      activeMenu={activeMenu}
      pendingReportCount={pendingReportCount}
      menuHrefs={{
        dashboard: "/dev/admin/a1-dashboard",
        funnel: "/dev/admin/a2-funnel",
        "event-logs": "/dev/admin/a6-event-logs",
        users: "/dev/admin/a5-users",
        rankings: "/dev/admin/a7-rewards",
        "feature-metrics": "/dev/admin/a3-metrics-ai",
        reports: "/dev/admin/a4-reports",
      }}
    >
      {content}
    </AdminLayout>
  );
}

/** a3 기능별 지표 탭 8개 상태. 피그마 프레임 이름이 탭마다 다르다(a3-기능별 지표는 AI 탭) */
const METRICS_STATES: PreviewState[] = METRICS_TABS.map(({ tab, label }) => ({
  slug: `a3-metrics-${tab}`,
  label: tab === "ai" ? "a3-기능별 지표" : `a3-기능별 지표-${label}`,
  route: ADMIN_PATHS.metrics(tab as MetricsTab),
  render: () =>
    withLayout("feature-metrics", <MetricsContainer tab={tab} metrics={SAMPLE_METRICS[tab]} />),
}));

export const ADMIN_STATES: PreviewState[] = [
  {
    slug: "a0-forbidden",
    label: "a0-권한 없음",
    route: ADMIN_PATHS.dashboard,
    render: () => <AdminForbidden />,
  },
  {
    slug: "a0-loading",
    label: "a0-로딩 (실제 라우트 처음 상태)",
    route: ADMIN_PATHS.dashboard,
    render: () => withLayout("dashboard", <DashboardContainer />),
  },
  {
    slug: "a0-load-error",
    label: "a0-불러오기 실패",
    route: ADMIN_PATHS.dashboard,
    render: () => withLayout("dashboard", <DashboardContainer hasError />),
  },
  {
    slug: "a1-dashboard",
    label: "a1-대시보드",
    route: ADMIN_PATHS.dashboard,
    render: () => withLayout("dashboard", <DashboardContainer dashboard={SAMPLE_DASHBOARD} />),
  },
  {
    slug: "a1-dashboard-anomaly",
    label: "a1-대시보드-이상 징후",
    route: ADMIN_PATHS.dashboard,
    render: () =>
      withLayout(
        "dashboard",
        <DashboardContainer dashboard={{ ...SAMPLE_DASHBOARD, anomaly: SAMPLE_ANOMALY }} />,
      ),
  },
  {
    slug: "a1-dashboard-empty",
    label: "a1-대시보드-데이터 없음",
    route: ADMIN_PATHS.dashboard,
    render: () =>
      withLayout(
        "dashboard",
        <DashboardContainer dashboard={EMPTY_DASHBOARD} initialPeriod="TODAY" />,
      ),
  },
  {
    slug: "a2-funnel",
    label: "a2-퍼널",
    route: ADMIN_PATHS.funnels,
    render: () => withLayout("funnel", <FunnelContainer funnel={SAMPLE_FUNNEL} />),
  },
  {
    slug: "a6-event-logs",
    label: "a6-이벤트 로그",
    route: ADMIN_PATHS.events,
    render: () => withLayout("event-logs", <EventLogContainer events={SAMPLE_EVENT_LOGS} />),
  },
  {
    slug: "a6-event-logs-empty",
    label: "a6-이벤트 로그-검색 결과 없음",
    route: ADMIN_PATHS.events,
    render: () =>
      withLayout(
        "event-logs",
        <EventLogContainer events={[]} initialEventName="recipe_generatd" />,
      ),
  },
  {
    slug: "a4-reports",
    label: "a4-신고 관리 (처리 대기)",
    route: ADMIN_PATHS.reports,
    render: () =>
      withLayout(
        "reports",
        <ReportListContainer
          pending={SAMPLE_PENDING_REPORTS}
          pendingCount={SAMPLE_PENDING_COUNT}
        />,
      ),
  },
  {
    slug: "a4-reports-done",
    label: "a4-신고 관리 (처리 완료)",
    route: ADMIN_PATHS.reports,
    render: () =>
      withLayout(
        "reports",
        <ReportListContainer
          done={SAMPLE_HANDLED_REPORTS}
          pendingCount={SAMPLE_PENDING_COUNT}
          initialTab="done"
        />,
      ),
  },
  {
    slug: "a4-reports-empty",
    label: "a4-신고 관리-처리할 신고 없음",
    route: ADMIN_PATHS.reports,
    render: () => withLayout("reports", <ReportListContainer pending={[]} pendingCount={0} />, 0),
  },
  {
    slug: "a4.1-detail",
    label: "a4.1-신고 상세",
    route: `${ADMIN_PATHS.reports}/101`,
    render: () => withLayout("reports", <ReportDetailContainer report={SAMPLE_REPORT_DETAIL} />),
  },
  {
    slug: "a4.1-confirm-violation",
    label: "a4.1-위반 확인",
    route: `${ADMIN_PATHS.reports}/101`,
    render: () =>
      withLayout(
        "reports",
        <ReportDetailContainer report={SAMPLE_REPORT_DETAIL} initialAction="VIOLATION" />,
      ),
  },
  {
    slug: "a4.1-confirm-no-issue",
    label: "a4.1-문제 없음 확인",
    route: `${ADMIN_PATHS.reports}/101`,
    render: () =>
      withLayout(
        "reports",
        <ReportDetailContainer report={SAMPLE_REPORT_DETAIL} initialAction="NO_ISSUE" />,
      ),
  },
  {
    slug: "a4.1-confirm-delete",
    label: "a4.1-글 삭제 확인",
    route: `${ADMIN_PATHS.reports}/101`,
    render: () =>
      withLayout(
        "reports",
        <ReportDetailContainer report={SAMPLE_REPORT_DETAIL} initialAction="DELETED" />,
      ),
  },
  {
    slug: "a4.1-handled",
    label: "a4.1-처리 끝남",
    route: `${ADMIN_PATHS.reports}/101`,
    render: () => withLayout("reports", <ReportDetailContainer report={SAMPLE_HANDLED_DETAIL} />),
  },
  {
    slug: "a4.1-toast-handled",
    label: "a4.1-처리 완료 토스트",
    route: `${ADMIN_PATHS.reports}/101`,
    render: () =>
      withLayout(
        "reports",
        <ReportDetailContainer report={SAMPLE_HANDLED_DETAIL} initialToast="handled" />,
      ),
  },
  {
    slug: "a4.1-toast-already-handled",
    label: "a4.1-이미 처리됨",
    route: `${ADMIN_PATHS.reports}/101`,
    render: () =>
      withLayout(
        "reports",
        <ReportDetailContainer report={SAMPLE_REPORT_DETAIL} initialToast="alreadyHandled" />,
      ),
  },
  {
    slug: "a4.1-fourth-warning",
    label: "a4.1-4차 제재 안내",
    route: `${ADMIN_PATHS.reports}/101`,
    render: () =>
      withLayout("reports", <ReportDetailContainer report={SAMPLE_FOURTH_WARNING_DETAIL} />),
  },
  {
    slug: "a5-users",
    label: "a5-사용자 관리",
    route: ADMIN_PATHS.users,
    render: () => withLayout("users", <UserManagementContainer users={SAMPLE_USERS} />),
  },
  {
    slug: "a5-users-adjust",
    label: "a5-사용자 관리-생성 횟수 조정",
    route: ADMIN_PATHS.users,
    render: () =>
      withLayout(
        "users",
        <UserManagementContainer
          users={SAMPLE_USERS}
          initialModal="adjust"
          initialReason="금주의 레시피 보상 누락 보정"
        />,
      ),
  },
  {
    slug: "a5-users-reason-empty",
    label: "a5-사용자 관리-생성 횟수 조정-사유 비움",
    route: ADMIN_PATHS.users,
    render: () =>
      withLayout(
        "users",
        <UserManagementContainer users={SAMPLE_USERS} initialModal="reason-empty" />,
      ),
  },
  {
    slug: "a5-users-empty",
    label: "a5-사용자 관리-검색 결과 없음",
    route: ADMIN_PATHS.users,
    render: () =>
      withLayout("users", <UserManagementContainer users={SAMPLE_USERS} initialSearch="#99999" />),
  },
  {
    slug: "a5-users-sanctioned",
    label: "a5-사용자 관리-제재 중",
    route: ADMIN_PATHS.users,
    render: () =>
      withLayout(
        "users",
        <UserManagementContainer users={SAMPLE_USERS} initialFilter="SANCTIONED" />,
      ),
  },
  {
    slug: "a5-users-no-sanctions",
    label: "a5-사용자 관리-제재 없는 사용자",
    route: ADMIN_PATHS.users,
    render: () =>
      withLayout(
        "users",
        <UserManagementContainer users={SAMPLE_USERS} initialSelectedId={10233} />,
      ),
  },
  {
    slug: "a5-users-permanent",
    label: "a5-사용자 관리-영구 정지",
    route: ADMIN_PATHS.users,
    render: () =>
      withLayout(
        "users",
        <UserManagementContainer users={SAMPLE_USERS} initialSelectedId={10501} />,
      ),
  },
  {
    slug: "a5-users-withdrawn",
    label: "a5-사용자 관리-탈퇴한 사용자",
    route: ADMIN_PATHS.users,
    render: () =>
      withLayout("users", <UserManagementContainer users={SAMPLE_USERS} initialSearch="#10044" />),
  },
  {
    slug: "a5-users-adjusted",
    label: "a5-사용자 관리-조정 완료 토스트",
    route: ADMIN_PATHS.users,
    render: () =>
      withLayout(
        "users",
        <UserManagementContainer
          users={SAMPLE_USERS.map((user) =>
            user.userId === 10087 && user.quota
              ? { ...user, quota: { ...user.quota, rewardRemaining: 8 } }
              : user,
          )}
          initialToast="생성 횟수를 2회 늘렸어요"
        />,
      ),
  },
  {
    slug: "a7-rewards",
    label: "a7-랭킹·보상",
    route: ADMIN_PATHS.weeklyRewards,
    render: () => withLayout("rankings", <WeeklyRewardsContainer data={SAMPLE_REWARDS} />),
  },
  {
    slug: "a7-rewards-empty",
    label: "a7-랭킹·보상-보상 없음",
    route: ADMIN_PATHS.weeklyRewards,
    render: () => withLayout("rankings", <WeeklyRewardsContainer data={EMPTY_REWARDS} />),
  },
  {
    slug: "a7-rewards-fewer",
    label: "a7-랭킹·보상-3개 미만",
    route: ADMIN_PATHS.weeklyRewards,
    render: () => withLayout("rankings", <WeeklyRewardsContainer data={FEWER_REWARDS} />),
  },
  ...METRICS_STATES,
  {
    slug: "a3-metrics-loading",
    label: "a3-기능별 지표 로딩 (실제 라우트 처음 상태)",
    route: ADMIN_PATHS.metrics("registration"),
    render: () => withLayout("feature-metrics", <MetricsContainer tab="registration" />),
  },
  {
    slug: "a3-metrics-load-error",
    label: "a3-기능별 지표 불러오기 실패",
    route: ADMIN_PATHS.metrics("registration"),
    render: () => withLayout("feature-metrics", <MetricsContainer tab="registration" hasError />),
  },
];
