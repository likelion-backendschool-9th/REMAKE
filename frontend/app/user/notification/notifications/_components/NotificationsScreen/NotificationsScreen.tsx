"use client";

import { useNotificationListQuery } from "../../_lib/queries";
import { NotificationsContainer } from "../NotificationsContainer/NotificationsContainer";

/** 알림 화면 실제 연결: 목록을 API 44에서 받아 컨테이너에 넘긴다. 열람 이벤트(E68)는 쿼리에서 보낸다 */
export function NotificationsScreen() {
  const query = useNotificationListQuery();

  return (
    <NotificationsContainer
      notifications={query.data?.items}
      isError={query.isError}
      onRetry={() => void query.refetch()}
    />
  );
}
