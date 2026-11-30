import { useInfiniteQuery, useQueryClient } from "@tanstack/react-query";

import { api, unwrap } from "@/lib/api/client";
import { FIRST_PAGE, getNextPageParam, PAGE_SIZE } from "@/lib/api/paging";
import { track } from "@/lib/events";
import { notificationKeys, notificationSummaryOptions } from "@/lib/queries/notifications";

import { type NotificationItem, toNotificationItem } from "./notifications";

/** 알림 목록 한 페이지(화면 값으로 바꾼 것) */
type NotificationPage = { items: NotificationItem[]; page: number; hasNext: boolean };

/**
 * 알림 목록(API 44), 20개씩 무한 스크롤. 이 요청을 보내면 서버가 안 읽은 알림을 모두 읽음으로 바꾼다.
 * 그래서 첫 페이지를 받기 전에 안 읽은 수를 먼저 받아 두고(E68 unread_count), 받은 뒤 요약 캐시를 비운다.
 * 다음 페이지(목록 끝 LoadMore)에서는 요약·열람 이벤트를 다시 하지 않는다.
 * 화면을 열 때마다 새로 받는다(staleTime 0). 창 포커스·재연결로는 다시 받지 않는다(열람 이벤트가 화면 열림마다 한 번만 나가도록).
 */
export function useNotificationListQuery() {
  const queryClient = useQueryClient();

  return useInfiniteQuery({
    queryKey: notificationKeys.list(),
    initialPageParam: FIRST_PAGE,
    getNextPageParam,
    staleTime: 0,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
    queryFn: async ({ pageParam }): Promise<NotificationPage> => {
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

      return {
        items: page.content.map(toNotificationItem),
        page: page.page,
        hasNext: page.hasNext,
      };
    },
  });
}
