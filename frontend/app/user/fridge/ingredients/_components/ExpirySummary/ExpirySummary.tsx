"use client";

import type { ExpiryStatus } from "@/components/ExpiryLabel/ExpiryLabel";
import { useLiquidGlass } from "@/components/LiquidGlass/useLiquidGlass";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import type { GlassEffect } from "@/lib/liquid-glass";

import { STATUS_LABEL, STATUS_ORDER } from "../../_lib/fridge";

import styles from "./ExpirySummary.module.css";

type ExpirySummaryProps = {
  counts: Record<ExpiryStatus, number>;
  /** 지금 거른 단계. 없으면 전체 */
  selected: ExpiryStatus | null;
  /** 누르면 그 단계로 거른다. 같은 단계를 다시 누르면 전체로 */
  onSelect: (status: ExpiryStatus | null) => void;
  isLoading?: boolean;
};

/** 피그마 p2-냉장고 요약 숫자 카드(5784:6227)의 GLASS: 굴절 0.8, 깊이 10, 빛 315°(=-45°) 1, 분산 0.5, 흐림 0 */
const SUMMARY_GLASS: GlassEffect = {
  refraction: 0.8,
  depth: 10,
  dispersion: 0.5,
  lightAngle: 315,
  lightIntensity: 1,
  frost: 0,
};

/**
 * 피그마 디자인 시스템 > 요약 숫자 카드(ExpirySummary). 위험·임박·여유 개수. 누르면 그 단계로 거른다.
 * 카드는 얼음 그림 위에 뜨는 리퀴드 글라스다(useLiquidGlass).
 */
export function ExpirySummary({
  counts,
  selected,
  onSelect,
  isLoading = false,
}: ExpirySummaryProps) {
  const { ref, style, layers } = useLiquidGlass<HTMLDivElement>(SUMMARY_GLASS, {
    fallbackBlur: 2,
  });
  return (
    <div
      ref={ref}
      className={styles.card}
      style={style}
      role="group"
      aria-label="소비기한 단계별 개수"
    >
      {layers}
      {STATUS_ORDER.map((status) => (
        <button
          key={status}
          type="button"
          className={styles.cell}
          aria-pressed={selected === status}
          onClick={() => onSelect(selected === status ? null : status)}
        >
          <span className={styles.label}>
            <span className={styles.dot} data-status={status} aria-hidden="true" />
            {STATUS_LABEL[status]}
          </span>
          <span className={styles.countSlot}>
            {isLoading ? (
              <Skeleton width="0.8125rem" height="1.1875rem" radius="var(--radius-xs)" />
            ) : (
              <span className={styles.count}>{counts[status]}</span>
            )}
          </span>
        </button>
      ))}
    </div>
  );
}
