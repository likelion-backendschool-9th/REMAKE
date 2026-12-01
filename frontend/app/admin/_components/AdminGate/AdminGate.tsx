"use client";

import type { ReactNode } from "react";

import { ResultState } from "@/components/ResultState/ResultState";
import { SmallButton } from "@/components/SmallButton/SmallButton";
import { isApiError } from "@/lib/api/client";
import { useProfileQuery } from "@/lib/queries/profile";

import { DEFAULT_ADMIN_PERIOD } from "../../_lib/period";
import { useAdminDashboardQuery } from "../../monitoring/_lib/queries";
import { AdminForbidden } from "../AdminForbidden/AdminForbidden";
import { AdminLayout } from "../AdminLayout/AdminLayout";

import styles from "./AdminGate.module.css";

type AdminGateProps = {
  children: ReactNode;
};

/**
 * /admin 진입. 프로필 role이 ADMIN일 때만 사이드 메뉴와 본문을 연다.
 * 대기 신고 수는 대시보드(API 61)의 pendingReportCount를 쓴다. 신고 목록 API(65)가 생기기 전이다.
 */
export function AdminGate({ children }: AdminGateProps) {
  const profile = useProfileQuery();
  const isAdmin = profile.data?.role === "ADMIN";
  const dashboard = useAdminDashboardQuery(DEFAULT_ADMIN_PERIOD, true, isAdmin);

  if (profile.isPending) {
    return <GateStatus label="운영자 권한을 확인하고 있어요" />;
  }

  if (profile.isError && !isDenied(profile.error)) {
    return (
      <GateStatus label="운영자 화면을 확인하지 못했어요" onRetry={() => void profile.refetch()} />
    );
  }

  if (!isAdmin) return <AdminForbidden />;

  return (
    <AdminLayout pendingReportCount={dashboard.data?.pendingReportCount ?? 0}>
      {children}
    </AdminLayout>
  );
}

function isDenied(error: unknown): boolean {
  return (
    isApiError(error) &&
    (error.status === 401 || error.status === 403 || error.code === "FORBIDDEN")
  );
}

function GateStatus({ label, onRetry }: { label: string; onRetry?: () => void }) {
  return (
    <main className={styles.page}>
      <ResultState
        variant={onRetry ? "error" : "loading"}
        title={label}
        action={
          onRetry ? (
            <SmallButton tone="outline" onClick={onRetry}>
              다시 시도하기
            </SmallButton>
          ) : undefined
        }
      />
    </main>
  );
}
