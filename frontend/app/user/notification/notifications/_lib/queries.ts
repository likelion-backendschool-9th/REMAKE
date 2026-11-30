import { useQuery, useQueryClient } from "@tanstack/react-query";

import { api, unwrap } from "@/lib/api/client";
import { track } from "@/lib/events";
import { notificationKeys, notificationSummaryOptions } from "@/lib/queries/notifications";

import { type NotificationItem, toNotificationItem } from "./notifications";

/** 목록은 첫 페이지(20개)만 받는다. hasNext면 이어 불러오기는 아직 없다 */
const PAGE_SIZE = 20;

/**
 * 알림 목록(API 44). 이 요청을 보내면 서버가 안 읽은 알림을 모두 읽음으로 바꾼다.
 * 그래서 목록을 받기 전에 안 읽은 수를 먼저 받아 두고(E68 unread_count), 받은 뒤 요약 캐시를 비운다.
 * 화면을 열 때마다 새로 받는다(staleTime 0). 창 포커스·재연결로는 다시 받지 않는다(열람 이벤트가 화면 열림마다 한 번만 나가도록).
 */
export function useNotificationListQuery() {
  const queryClient = useQueryClient();

  return useQuery({
    queryKey: [...notificationKeys.list(), { page: 0 }],
    staleTime: 0,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
    queryFn: async () => {
      // 요약을 못 받아도 목록은 보여 준다. 그때는 열람 이벤트를 보내지 않는다
      const unreadBefore = await queryClient
        .fetchQuery({ ...notificationSummaryOptions, staleTime: 0 })
        .then((summary) => summary.unreadCount)
        .catch(() => null);

      const page = unwrap(
        await api.GET("/api/v1/user/notifications", {
          params: { query: { page: 0, size: PAGE_SIZE } },
        }),
      );

      await queryClient.invalidateQueries({ queryKey: notificationKeys.summary() });
      if (unreadBefore !== null) track("notification_list_viewed", { unread_count: unreadBefore });

      const items: NotificationItem[] = page.content.map(toNotificationItem);
      return { items };
    },
  });
}
