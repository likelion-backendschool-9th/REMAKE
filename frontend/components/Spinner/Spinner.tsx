import type { CSSProperties } from "react";

import { cx } from "@/lib/cx";

import styles from "./Spinner.module.css";

type SpinnerProps = {
  /** 지름(px). 기본 24(목록 끝 더 불러오기). 결과 안내(ResultState)의 큰 로딩은 72 */
  size?: number;
  /**
   * 스크린 리더가 읽을 문구. 기본 "불러오는 중".
   * 둘레에서 이미 로딩을 알리고 있으면(예: role="status"인 ResultState 안) null로 넘겨 그림만 그린다
   */
  label?: string | null;
  className?: string;
};

/**
 * 공용 로딩 스피너. 피그마 디자인 시스템 > 7. 결과 안내의 로딩과 같은 모양이다:
 * 연한 바탕 원(bg/primary-subtle) 위에 파란 호(brand/primary)가 1초에 한 바퀴 돈다. 굵기는 지름의 1/12.
 * 움직임 줄이기 설정이면 3초에 한 바퀴로 느리게 돈다(멈추면 로딩 중인지 알 수 없어서 완전히 멈추지는 않는다).
 * 예: 무한 스크롤 목록 끝 <Spinner />, 버튼 옆 작은 로딩 <Spinner size={16} />
 */
export function Spinner({ size = 24, label = "불러오는 중", className }: SpinnerProps) {
  const style = { "--spinner-size": `${size / 16}rem` } as CSSProperties;
  const svg = (
    <svg className={styles.svg} viewBox="0 0 72 72" fill="none" aria-hidden="true">
      <circle cx="36" cy="36" r="25" strokeWidth="6" className={styles.track} />
      <circle
        cx="36"
        cy="36"
        r="25"
        strokeWidth="6"
        strokeLinecap="round"
        pathLength="100"
        strokeDasharray="60 100"
        className={styles.arc}
      />
    </svg>
  );

  if (label === null) {
    return (
      <span className={cx(styles.spinner, className)} style={style} aria-hidden="true">
        {svg}
      </span>
    );
  }
  return (
    <span className={cx(styles.spinner, className)} style={style} role="status">
      {svg}
      <span className={styles.label}>{label}</span>
    </span>
  );
}
