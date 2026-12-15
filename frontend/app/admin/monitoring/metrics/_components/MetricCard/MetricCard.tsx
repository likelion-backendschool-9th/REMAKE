import { Fragment } from "react";

import { Badge, type BadgeTone } from "@/components/Badge/Badge";

import type { MetricCardData, MetricStatus } from "../../_lib/metrics";

import styles from "./metricCard.module.css";

const STATUS_BADGE: Record<MetricStatus, { tone: BadgeTone; label: string }> = {
  achieved: { tone: "safe", label: "달성" },
  trend: { tone: "neutral", label: "추세" },
  missed: { tone: "danger", label: "미달" },
};

/** a3 지표 카드: 이름과 목표 배지, 큰 값, 지표 번호와 목표 글. 값이 없으면 "-"를 보이고 배지는 숨긴다 */
export function MetricCard({ metric }: { metric: MetricCardData }) {
  const badge = metric.value !== null && metric.status ? STATUS_BADGE[metric.status] : null;
  return (
    <article className={styles.card}>
      <div className={styles.header}>
        <h2 className={styles.name}>{metric.name}</h2>
        {badge && <Badge tone={badge.tone}>{badge.label}</Badge>}
      </div>
      <p className={styles.value}>{metric.value === null ? "-" : withCodeBreaks(metric.value)}</p>
      <p className={styles.caption}>
        {metric.code} · {metric.caption}
      </p>
    </article>
  );
}

/** error_code처럼 밑줄로 이은 긴 코드는 단어 중간이 아니라 밑줄 뒤에서 줄을 바꾼다(예: RECEIPT_NOT_ / RECOGNIZED) */
function withCodeBreaks(value: string) {
  const parts = value.split("_");
  return parts.map((part, index) => (
    // 같은 값 안에서 순서가 바뀌지 않는 조각이라 순번을 key로 쓴다
    <Fragment key={index}>
      {part}
      {index < parts.length - 1 && (
        <>
          _<wbr />
        </>
      )}
    </Fragment>
  ));
}
