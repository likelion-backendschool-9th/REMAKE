"use client";

import { useNotificationListQuery } from "../../_lib/queries";
import { NotificationsContainer } from "../NotificationsContainer/NotificationsContainer";

/**
 * 알림 화면 실제 연결: 목록을 API 44에서 페이지 단위로 받아 컨테이너에 넘긴다. 열람 이벤트(E68)는 쿼리에서 보낸다.
 * 다음 페이지 요청이 실패해도 받은 목록은 그대로 둔다(첫 페이지 실패일 때만 오류 화면).
 */
export function NotificationsScreen() {
  const query = useNotificationListQuery();

  return (
    <NotificationsContainer
      notifications={query.data}
      isError={query.isError && query.data === undefined}
      onRetry={() => void query.refetch()}
      hasNextPage={query.hasNextPage}
      onLoadMore={() => {
        if (!query.isFetchingNextPage) void query.fetchNextPage();
      }}
    />
  );
}
