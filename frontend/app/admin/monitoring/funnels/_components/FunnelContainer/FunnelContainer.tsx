"use client";

import { Skeleton } from "@/components/Skeleton/Skeleton";

import { AdminCard } from "../../../../_components/AdminCard/AdminCard";
import { AdminLoadError } from "../../../../_components/AdminLoadError/AdminLoadError";
import { AdminPageHeader } from "../../../../_components/AdminPageHeader/AdminPageHeader";
import { AdminPeriodFilter } from "../../../../_components/AdminPeriodFilter/AdminPeriodFilter";
import { FunnelChart } from "../../../../_components/FunnelChart/FunnelChart";
import { type FunnelContainerOptions, useFunnelContainer } from "./hook";

import styles from "./funnelContainer.module.css";

/**
 * a2 퍼널(M17). 핵심 흐름(로그인 → 요리 완료)과 영수증 경로(영수증 스캔 → 재료 등록)에서
 * 어느 단계에서 이탈하는지 본다. 불러오는 중 화면은 피그마에 없어 카드 자리에 스켈레톤을 둔다
 */
export function FunnelContainer(options: FunnelContainerOptions) {
  const { period, excludeSeed, setPeriod, setExcludeSeed, data, failed, retry } =
    useFunnelContainer(options);

  return (
    <>
      <AdminPageHeader
        title="퍼널"
        description="핵심 흐름에서 어느 단계에서 이탈하는지 봐요(M17)."
        actions={
          <AdminPeriodFilter
            period={period}
            onPeriodChange={setPeriod}
            excludeSeed={excludeSeed}
            onExcludeSeedChange={setExcludeSeed}
          />
        }
      />
      {failed ? (
        <AdminLoadError title="퍼널을 불러오지 못했어요" onRetry={retry} />
      ) : !data ? (
        <div className={styles.cards} aria-busy="true">
          <FunnelSkeletonCard rows={6} />
          <FunnelSkeletonCard rows={3} />
        </div>
      ) : (
        <div className={styles.cards}>
          <AdminCard title="핵심 흐름" meta="로그인 → 요리 완료">
            <FunnelChart steps={data.core} />
          </AdminCard>
          <AdminCard title="영수증 경로" meta="영수증 스캔 → 재료 등록">
            <FunnelChart steps={data.receipt} />
          </AdminCard>
        </div>
      )}
    </>
  );
}

/** 불러오는 중(피그마 없음): 제목과 단계 줄 자리 */
function FunnelSkeletonCard({ rows }: { rows: number }) {
  return (
    <div className={styles.skeletonCard}>
      <Skeleton width="7.5rem" height="1.125rem" />
      {Array.from({ length: rows }, (_, index) => (
        <Skeleton key={index} width="100%" height="1.75rem" />
      ))}
    </div>
  );
}
