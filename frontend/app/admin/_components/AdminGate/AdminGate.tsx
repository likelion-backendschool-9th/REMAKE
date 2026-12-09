"use client";

import { type ReactNode, useEffect, useState } from "react";

import { useQueryClient } from "@tanstack/react-query";

import { isApiError } from "@/api/client";
import { profileKeys } from "@/api/profile";
import { ResultState } from "@/components/ResultState/ResultState";
import { SmallButton } from "@/components/SmallButton/SmallButton";
import { useProfileQuery } from "@/hooks/profile";

import { DEFAULT_ADMIN_PERIOD } from "../../_lib/period";
import { useAdminDashboardQuery } from "../../monitoring/_lib/queries";
import { AdminForbidden } from "../AdminForbidden/AdminForbidden";
import { AdminLayout } from "../AdminLayout/AdminLayout";

import styles from "./adminGate.module.css";

type AdminGateProps = {
  children: ReactNode;
};

/**
 * /admin 진입. 프로필 role이 ADMIN일 때만 사이드 메뉴와 본문을 연다.
 * 대기 신고 수는 대시보드(API 61)의 pendingReportCount를 쓴다. 신고 목록 API(65)가 생기기 전이다.
 * 프로필은 ADMIN인데 어드민 API가 403 FORBIDDEN을 주면(쓰는 중에 권한이 회수됨) 화면별 오류 대신
 * 같은 a0 권한 없음을 보이고 프로필을 다시 받는다(#305). 401은 공통 처리(로그인 화면 이동)를 따른다.
 */
export function AdminGate({ children }: AdminGateProps) {
  const profile = useProfileQuery();
  const deniedByApi = useAdminApiForbidden();
  const isAdmin = profile.data?.role === "ADMIN" && !deniedByApi;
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

/** 어드민 조회(키가 "admin"으로 시작)·처리 요청이 403 FORBIDDEN을 받았는지 지켜본다 */
function useAdminApiForbidden(): boolean {
  const queryClient = useQueryClient();
  const [isForbidden, setForbidden] = useState(false);

  useEffect(() => {
    const deny = (error: unknown) => {
      if (!isForbiddenError(error)) return;
      setForbidden(true);
      void queryClient.invalidateQueries({ queryKey: profileKeys.all });
    };
    const stopQueries = queryClient.getQueryCache().subscribe((event) => {
      if (
        event.type === "updated" &&
        event.action.type === "error" &&
        event.query.queryKey[0] === "admin"
      ) {
        deny(event.action.error);
      }
    });
    // 운영자 화면에서 부르는 처리 요청은 어드민 API뿐이다(신고 처리·횟수 조정)
    const stopMutations = queryClient.getMutationCache().subscribe((event) => {
      if (event.type === "updated" && event.action.type === "error") deny(event.action.error);
    });
    return () => {
      stopQueries();
      stopMutations();
    };
  }, [queryClient]);

  return isForbidden;
}

function isForbiddenError(error: unknown): boolean {
  return isApiError(error) && (error.status === 403 || error.code === "FORBIDDEN");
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
