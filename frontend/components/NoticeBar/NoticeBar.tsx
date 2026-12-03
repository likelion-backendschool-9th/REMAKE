"use client";

import { useEffect, useMemo, useState } from "react";
import Link from "next/link";

import { CountBadge } from "@/components/CountBadge/CountBadge";
import { cx } from "@/lib/cx";
import { track } from "@/lib/events";

import styles from "./NoticeBar.module.css";

const ROTATE_MS = 3000;

type NoticeBarProps = {
  /** 가장 급한 알림 한 줄(서버가 주는 문구). messages가 없거나 1건 이하일 때 사용 */
  message: string;
  /** 안 읽은 알림 문구(최신순). 2건 이상이면 세로 페이드로 순환 */
  messages?: readonly string[];
  /** 안 읽은 알림 개수 */
  unreadCount: number;
  /** 누르면 갈 알림 화면 주소 */
  href: string;
  /** 보여 줄 알림이 없어 기본 문구("새로운 알림이 없어요")를 그리면 true. 글자를 text/placeholder로 */
  isEmpty?: boolean;
  className?: string;
};

/** 피그마 디자인 시스템 > 1. 앱 틀 > 알림 띠. 메인 헤더 안 알림 문구 + 개수. */
export function NoticeBar({
  message,
  messages,
  unreadCount,
  href,
  isEmpty = false,
  className,
}: NoticeBarProps) {
  const lines = useMemo(() => {
    if (messages && messages.length > 0) {
      return messages.filter((line) => line.length > 0);
    }
    return message ? [message] : [];
  }, [message, messages]);
  const rotate = lines.length > 1;
  const [tick, setTick] = useState(0);
  const [reduceMotion, setReduceMotion] = useState(false);
  const index = lines.length === 0 ? 0 : tick % lines.length;
  const shown = lines[index] ?? message;

  useEffect(() => {
    const media = window.matchMedia("(prefers-reduced-motion: reduce)");
    const sync = () => setReduceMotion(media.matches);
    sync();
    media.addEventListener("change", sync);
    return () => media.removeEventListener("change", sync);
  }, []);

  useEffect(() => {
    if (!rotate) return;
    const id = window.setInterval(() => {
      setTick((current) => current + 1);
    }, ROTATE_MS);
    return () => window.clearInterval(id);
  }, [rotate, lines.length]);

  return (
    <Link
      href={href}
      className={cx(styles.bar, className)}
      onClick={() => track("notification_banner_clicked", { unread_count: unreadCount })}
    >
      <span className={styles.viewport} aria-live="polite">
        <span
          key={`${index}-${shown}`}
          className={cx(styles.message, rotate && !reduceMotion && styles.slideIn)}
          data-empty={isEmpty || undefined}
        >
          {shown}
        </span>
      </span>
      {unreadCount > 0 && (
        <CountBadge count={unreadCount} label={`안 읽은 알림 ${unreadCount}개`} />
      )}
    </Link>
  );
}
