"use client";

import Link from "next/link";

import { CountBadge } from "@/components/CountBadge/CountBadge";
import { cx } from "@/lib/cx";
import { track } from "@/lib/events";
import { TRANSITION_FORWARD } from "@/lib/nav-transition";

import { type NoticeBarOptions, useNoticeBar } from "./hook";

import styles from "./noticeBar.module.css";

type NoticeBarProps = NoticeBarOptions & {
  /** 누르면 갈 알림 화면 주소 */
  href: string;
  /** 보여 줄 알림이 없어 기본 문구("새로운 알림이 없어요")를 그리면 true. 글자를 text/placeholder로 */
  isEmpty?: boolean;
  className?: string;
};

/** 피그마 디자인 시스템 > 1. 앱 틀 > 알림 띠. 메인 헤더 안 알림 문구 + 개수. */
export function NoticeBar({ href, isEmpty = false, className, ...options }: NoticeBarProps) {
  const { unreadCount } = options;
  const { index, shown, animateEnter, accessibleName, pause, resume } = useNoticeBar(options);

  return (
    <Link
      href={href}
      className={cx(styles.bar, className)}
      aria-label={accessibleName}
      transitionTypes={[...TRANSITION_FORWARD]}
      onClick={() => track("notification_banner_clicked", { unread_count: unreadCount })}
      onMouseEnter={pause}
      onMouseLeave={resume}
      onFocus={pause}
      onBlur={resume}
    >
      {/* 순환 문구는 aria-live 없이 시각만. 접근 가능한 이름은 최신 문구 + 개수 */}
      <span className={styles.viewport} aria-hidden="true">
        <span
          key={`${index}-${shown}`}
          className={cx(styles.message, animateEnter && styles.slideIn)}
          data-empty={isEmpty || undefined}
        >
          {shown}
        </span>
      </span>
      {unreadCount > 0 && (
        <span aria-hidden="true">
          <CountBadge count={unreadCount} />
        </span>
      )}
    </Link>
  );
}
