"use client";

import { useEffect, useState } from "react";
import Link from "next/link";

import { CountBadge } from "@/components/CountBadge/CountBadge";
import { cx } from "@/lib/cx";
import { track } from "@/lib/events";
import { TRANSITION_FORWARD } from "@/lib/nav-transition";

import styles from "./NoticeBar.module.css";

const ROTATE_MS = 10000;

type NoticeBarProps = {
  /** 가장 급한 알림 한 줄(서버가 주는 문구). messages가 없거나 1건 이하일 때 사용 */
  message: string;
  /** 안 읽은 알림 문구(최신순). 2건 이상이면 세로 페이드로 순환. 빈 문자열은 호출 측에서 걸러 둔다 */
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
  const lines = messages && messages.length > 0 ? messages : message ? [message] : [];
  const newest = lines[0] ?? "";
  // 같은 문구의 새 알림도 잡히게 개수까지 넣는다(요약에 id가 없음)
  const newestKey = `${newest}|${unreadCount}`;
  const [tick, setTick] = useState(0);
  const [seenNewestKey, setSeenNewestKey] = useState(newestKey);
  const [reduceMotion, setReduceMotion] = useState(false);
  const [hoverOrFocus, setHoverOrFocus] = useState(false);
  const [tabHidden, setTabHidden] = useState(false);

  // 최신 문구·개수가 바뀌면 처음부터 보여 준다(#480: 완료·실패 알림이 바로 보이게)
  if (seenNewestKey !== newestKey) {
    setSeenNewestKey(newestKey);
    setTick(0);
  }

  useEffect(() => {
    const media = window.matchMedia("(prefers-reduced-motion: reduce)");
    const sync = () => setReduceMotion(media.matches);
    sync();
    media.addEventListener("change", sync);
    return () => media.removeEventListener("change", sync);
  }, []);

  useEffect(() => {
    const syncHidden = () => setTabHidden(document.hidden);
    syncHidden();
    document.addEventListener("visibilitychange", syncHidden);
    return () => document.removeEventListener("visibilitychange", syncHidden);
  }, []);

  // 동작 줄이기면 순환하지 않고 최신 1건만. 호버·포커스·숨긴 탭이면 멈춤(WCAG 2.2.2)
  const rotate = lines.length > 1 && !reduceMotion;
  const paused = hoverOrFocus || tabHidden;
  const index = rotate ? tick % lines.length : 0;
  const shown = lines[index] ?? message;
  // 화면 이동으로 헤더가 다시 마운트될 때 첫 페인트에 slideIn이 돌면 알림 띠가 깜박인다.
  // 순환으로 tick이 올라간 뒤에만 입장을 쓴다(#390 / PR #720)
  const animateEnter = rotate && tick > 0;

  useEffect(() => {
    if (!rotate || paused) return;
    const id = window.setInterval(() => {
      setTick((current) => current + 1);
    }, ROTATE_MS);
    return () => window.clearInterval(id);
  }, [rotate, paused, lines.length]);

  // 순환 문구 대신 최신 문구를 이름에 넣어 스크린리더·음성 제어가 보이는 글을 읽게 한다(WCAG 2.5.3)
  const accessibleName =
    unreadCount > 0 ? `${newest}, 안 읽은 알림 ${unreadCount}개` : newest || "알림";

  return (
    <Link
      href={href}
      className={cx(styles.bar, className)}
      aria-label={accessibleName}
      transitionTypes={[...TRANSITION_FORWARD]}
      onClick={() => track("notification_banner_clicked", { unread_count: unreadCount })}
      onMouseEnter={() => setHoverOrFocus(true)}
      onMouseLeave={() => setHoverOrFocus(false)}
      onFocus={() => setHoverOrFocus(true)}
      onBlur={() => setHoverOrFocus(false)}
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
