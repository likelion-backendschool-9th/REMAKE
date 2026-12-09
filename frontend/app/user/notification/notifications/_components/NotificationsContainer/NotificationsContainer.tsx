"use client";

import { type ReactNode, useState } from "react";
import Link from "next/link";

import { EmptyState } from "@/components/EmptyState/EmptyState";
import { ListErrorState } from "@/components/ListErrorState/ListErrorState";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { TRANSITION_FORWARD } from "@/lib/nav-transition";

import { getNotificationHref, groupByDay, type NotificationItem } from "../../_lib/notifications";

import styles from "./notificationsContainer.module.css";

type NotificationsContainerProps = {
  /** 알림 목록(API 44, 최신순). 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  notifications?: NotificationItem[];
  /** 목록을 불러오지 못했을 때 */
  isError?: boolean;
  /** 실패 문구(getErrorMessage). 인터넷이 끊겼으면 "인터넷 연결을 확인해 주세요". 없으면 기본 문구 */
  errorMessage?: string;
  /** 실패 화면의 "다시 시도" */
  onRetry?: () => void;
  onOpenUnread?: (id: number) => void;
  /** 목록 아래(알림이 있을 때만). 실제 화면은 다음 페이지를 받는 공용 LoadMore를 넘긴다 */
  footer?: ReactNode;
};

/**
 * p6 알림. "오늘", "1일 전" … 묶음으로 보인다(domain-rules 6).
 * 소비기한 알림을 누르면 읽음 처리한다. 식단표 알림은 읽음 처리 요청과 화면 이동을 함께 시작한다.
 * 읽은 알림은 점과 글자를 흐리게 보인다.
 * 20개가 넘으면 목록 끝(footer, 공용 LoadMore)에서 이어 받는다(무한 스크롤: 받는 중 스피너, 실패하면 "다시 불러오기", 피그마 없음).
 */
export function NotificationsContainer({
  notifications,
  isError = false,
  errorMessage = "알림을 불러오지 못했어요",
  onRetry,
  onOpenUnread,
  footer,
}: NotificationsContainerProps) {
  const isLoading = !notifications && !isError;

  return (
    <>
      <SubHeader title="알림" backHref="/user/fridge/ingredients" />
      <main className={styles.main} aria-busy={isLoading || undefined}>
        {isError ? (
          <ListErrorState message={errorMessage} onRetry={onRetry} />
        ) : !notifications ? (
          <section className={styles.group}>
            <h2 className={styles.groupTitle}>오늘</h2>
            <div className={styles.skeletons}>
              <Skeleton width="100%" height="2.25rem" />
              <Skeleton width="100%" height="2.25rem" />
            </div>
          </section>
        ) : notifications.length === 0 ? (
          // 피그마 p6-알람-빈 리스트: 공용 빈 상태. 문구는 "현재 알림이 없어요".
          // main 위 여백이 이미 피그마 위 여백(space/30) 자리라, 컴포넌트 위 여백만큼 올려 "오늘"과 같은 높이에서 시작한다
          <div className={styles.empty}>
            <EmptyState>현재 알림이 없어요</EmptyState>
          </div>
        ) : (
          <>
            <NotificationGroups notifications={notifications} onOpenUnread={onOpenUnread} />
            {footer}
          </>
        )}
      </main>
    </>
  );
}

/**
 * 알림 묶음 목록. 묶음 기준 "오늘"은 이 목록을 처음 그린 순간으로 고정한다.
 * 알림이 있을 때만 그려지므로, 미리 그려 두는 빈 화면(불러오는 중)에서는 시각을 읽지 않는다(cacheComponents)
 */
function NotificationGroups({
  notifications,
  onOpenUnread,
}: Pick<NotificationsContainerProps, "onOpenUnread"> & { notifications: NotificationItem[] }) {
  const [now] = useState(() => new Date());
  return groupByDay(notifications, now).map((group) => (
    <section key={group.label} className={styles.group}>
      <h2 className={styles.groupTitle}>{group.label}</h2>
      <ul className={styles.list}>
        {group.items.map((item) => {
          const href = getNotificationHref(item);
          const openUnread = item.read ? undefined : onOpenUnread;
          return (
            <li key={item.id} className={styles.item} data-read={item.read || undefined}>
              {href ? (
                <Link
                  href={href}
                  className={styles.link}
                  onNavigate={openUnread && (() => openUnread(item.id))}
                  transitionTypes={[...TRANSITION_FORWARD]}
                >
                  {item.message}
                </Link>
              ) : openUnread ? (
                <button
                  type="button"
                  className={styles.readButton}
                  aria-label={`읽음으로 표시: ${item.message}`}
                  onClick={() => openUnread(item.id)}
                >
                  {item.message}
                </button>
              ) : (
                item.message
              )}
            </li>
          );
        })}
      </ul>
    </section>
  ));
}
