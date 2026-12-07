"use client";

import { useRef } from "react";
import { useRouter } from "next/navigation";

import { LoadMore } from "@/components/LoadMore/LoadMore";
import { getErrorMessage } from "@/lib/error-messages";
import { showFlashToast } from "@/lib/flash-toast";

import { useMarkNotificationReadMutation, useNotificationListQuery } from "../../_lib/queries";
import { NotificationsContainer } from "../NotificationsContainer/NotificationsContainer";

/**
 * 알림 화면 실제 연결: 목록을 API 44에서 페이지 단위로 받아 컨테이너에 넘긴다. 열람 이벤트(E68)는 쿼리에서 보낸다.
 * 목록 끝(공용 LoadMore)에서 다음 페이지를 받고, 받는 동안 스피너를, 실패하면 "다시 불러오기"를 보인다.
 * 다음 페이지·재조회가 실패해도 캐시에 받은 목록이 있으면 그대로 둔다(data === undefined일 때만 오류 화면).
 */
export function NotificationsScreen() {
  const query = useNotificationListQuery();
  const { mutateAsync: markRead } = useMarkNotificationReadMutation();
  const router = useRouter();
  const pending = useRef(false);

  async function openUnreadNotification(id: number, href: string | null) {
    if (pending.current) return;
    pending.current = true;
    try {
      await markRead(id);
      if (href) router.push(href);
    } catch {
      showFlashToast("알림을 읽음 처리하지 못했어요. 다시 시도해 주세요.", "error");
    } finally {
      pending.current = false;
    }
  }

  return (
    <NotificationsContainer
      notifications={query.data}
      isError={query.isError && query.data === undefined}
      errorMessage={getErrorMessage(query.error)}
      onRetry={() => void query.refetch()}
      onOpenUnread={openUnreadNotification}
      footer={<LoadMore query={query} errorMessage="알림을 더 불러오지 못했어요" />}
    />
  );
}
