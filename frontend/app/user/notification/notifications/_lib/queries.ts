import { useInfiniteQuery, useQueryClient } from "@tanstack/react-query";

import { api, unwrap } from "@/lib/api/client";
import { FIRST_PAGE, getNextPageParam, PAGE_SIZE } from "@/lib/api/paging";
import { track } from "@/lib/events";
import { notificationKeys, notificationSummaryOptions } from "@/lib/queries/notifications";

import { type NotificationItem, toNotificationItem } from "./notifications";

/**
 * 알림 목록(API 44)을 페이지 단위로 받는다(20개씩, 공용 lib/api/paging.ts). 다음 페이지는 응답의 hasNext가 true일 때만 있다.
 * 이 요청을 보내면 서버가 안 읽은 알림을 모두 읽음으로 바꾼다(페이지마다 같은 동작).
 * 첫 페이지를 받을 때만 안 읽은 수를 먼저 받아 두고(E68 unread_count), 받은 뒤 요약 캐시를 비우고 열람 이벤트를 보낸다.
 * 화면을 열 때마다 첫 페이지부터 새로 받는다(staleTime 0). 창 포커스·재연결로는 다시 받지 않는다.
 */
export function useNotificationListQuery() {
  const queryClient = useQueryClient();

  return useInfiniteQuery({
    queryKey: notificationKeys.list(),
    initialPageParam: FIRST_PAGE,
    staleTime: 0,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
    queryFn: async ({ pageParam }) => {
      const isFirstPage = pageParam === FIRST_PAGE;

      // 요약을 못 받아도 목록은 보여 준다. 그때는 열람 이벤트를 보내지 않는다
      const unreadBefore = isFirstPage
        ? await queryClient
            .fetchQuery({ ...notificationSummaryOptions, staleTime: 0 })
            .then((summary) => summary.unreadCount)
            .catch(() => null)
        : null;

      const page = unwrap(
        await api.GET("/api/v1/user/notifications", {
          params: { query: { page: pageParam, size: PAGE_SIZE } },
        }),
      );

      if (isFirstPage) {
        await queryClient.invalidateQueries({ queryKey: notificationKeys.summary() });
        if (unreadBefore !== null)
          track("notification_list_viewed", { unread_count: unreadBefore });
      }

      return page;
    },
    getNextPageParam,
    // 받은 페이지를 모두 이어 붙여 화면 값(알림 배열)으로 바꾼다
    select: (data): NotificationItem[] =>
      data.pages.flatMap((page) => page.content.map(toNotificationItem)),
  });
}
