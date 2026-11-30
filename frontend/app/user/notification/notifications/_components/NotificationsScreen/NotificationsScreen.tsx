"use client";

import { useMemo } from "react";

import { LoadMore } from "@/components/LoadMore/LoadMore";

import { useNotificationListQuery } from "../../_lib/queries";
import { NotificationsContainer } from "../NotificationsContainer/NotificationsContainer";

/**
 * 알림 화면 실제 연결: 목록을 API 44에서 20개씩 받아 컨테이너에 넘기고, 목록 끝(LoadMore)에서 다음 페이지를 받는다.
 * 열람 이벤트(E68)는 첫 페이지를 받을 때 쿼리에서 보낸다
 */
export function NotificationsScreen() {
  const query = useNotificationListQuery();
  const notifications = useMemo(
    () => query.data?.pages.flatMap((page) => page.items),
    [query.data],
  );

  return (
    <NotificationsContainer
      notifications={notifications}
      isError={query.isError && !query.isFetchNextPageError}
      onRetry={() => void query.refetch()}
      footer={<LoadMore query={query} errorMessage="알림을 더 불러오지 못했어요" />}
    />
  );
}
