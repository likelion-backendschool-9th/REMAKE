import type { ReactNode } from "react";

import { cx } from "@/lib/cx";

import styles from "./Snackbar.module.css";

/** 스낵바가 보이는 시간(ms). useTimedToast(null, SNACKBAR_VISIBLE_MS)로 넘긴다 */
export const SNACKBAR_VISIBLE_MS = 5000;

type SnackbarProps = {
  /** 오른쪽 글자 버튼(text/primary). 예: { label: "구독 하기", onClick } */
  action?: { label: string; onClick: () => void };
  /** true면 아래로 내려가며 사라지는 애니메이션. 다 사라진 뒤 지우는 건 쓰는 쪽(useTimedToast)이 한다 */
  isLeaving?: boolean;
  /** 사라지는 애니메이션이 끝났을 때. 여기서 스낵바를 지운다(useTimedToast의 remove) */
  onLeft?: () => void;
  children: ReactNode;
  className?: string;
};

/**
 * 피그마 p5-식단표-식단표 횟수 모두 소진(6313:4528)의 스낵바: 토스트와 같은 띠(bg/toast, radius 12, 높이 48)에
 * 왼쪽 문구(text/on-color) + 오른쪽 글자 버튼(text/primary). 토스트처럼 아래에서 올라오고 isLeaving이면 아래로 내려가며 사라진다.
 * 화면 위치는 띄우는 쪽에서 정하고, 보이는 시간은 useTimedToast(null, SNACKBAR_VISIBLE_MS)가 정한다.
 * 문구를 바꿔 끼우면 읽히도록 항상 그려져 있는 aria-live 영역 안에 넣는다(blueprint §6.3).
 */
export function Snackbar({
  action,
  isLeaving = false,
  onLeft,
  children,
  className,
}: SnackbarProps) {
  return (
    <div
      className={cx(styles.snackbar, className)}
      data-leaving={isLeaving || undefined}
      onAnimationEnd={() => {
        if (isLeaving) onLeft?.();
      }}
    >
      <p className={styles.text}>{children}</p>
      {action && (
        <button type="button" className={styles.action} onClick={action.onClick}>
          {action.label}
        </button>
      )}
    </div>
  );
}
