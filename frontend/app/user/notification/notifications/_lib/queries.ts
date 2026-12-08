import {
  type InfiniteData,
  type QueryClient,
  useInfiniteQuery,
  useMutation,
  useQueryClient,
} from "@tanstack/react-query";

import { api, unwrap } from "@/lib/api/client";
import { FIRST_PAGE, flattenPages, getNextPageParam, PAGE_SIZE } from "@/lib/api/paging";
import { type components } from "@/lib/api/schema";
import { track } from "@/lib/events";
import { STALE_TIME } from "@/lib/queries/cache-policy";
import { notificationKeys, notificationSummaryOptions } from "@/lib/queries/notifications";

import { type NotificationItem, toNotificationItem } from "./notifications";

type NotificationPageParam = { page: number; openedAt?: string };
const initialPageParam: NotificationPageParam = { page: FIRST_PAGE };

/**
 * 알림 목록(API 44)을 페이지 단위로 받는다(20개씩, 공용 lib/api/paging.ts). 다음 페이지는 응답의 hasNext가 true일 때만 있다.
 * 다음 페이지는 첫 응답의 openedAt을 그대로 보내 같은 방문에 들어올 알림 범위를 유지한다.
 * 첫 페이지를 받을 때만 안 읽은 수를 조회하고(E68 unread_count) 열람 이벤트를 보낸다.
 * 화면을 열 때마다 새로 받는다(staleTime 0). 창 포커스·재연결로는 다시 받지 않는다(열람 이벤트가 화면 열림마다 한 번만 나가도록).
 * gcTime 0이라 화면을 나가면 캐시가 바로 지워져, 다시 열 때 쌓인 페이지를 전부 다시 받지 않고 첫 페이지만 받는다.
 * (resetQueries는 나갈 때 관찰자가 남은 채로 첫 페이지·E68을 한 번 더 보내므로 쓰지 않는다.)
 * select에서 flattenPages로 이어 붙이며, 페이지 사이에 목록이 밀려 같은 id가 다시 오면 처음 것만 남긴다.
 */
export function useNotificationListQuery() {
  const queryClient = useQueryClient();

  return useInfiniteQuery({
    queryKey: notificationKeys.list(),
    initialPageParam,
    staleTime: STALE_TIME.realtime,
    gcTime: 0,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
    queryFn: async ({ pageParam: { page: pageNumber, openedAt }, signal }) => {
      const isFirstPage = pageNumber === FIRST_PAGE;

      // 요약을 못 받아도 목록은 보여 준다. 그때는 열람 이벤트를 보내지 않는다
      const unreadBefore = isFirstPage
        ? await queryClient
            .fetchQuery({ ...notificationSummaryOptions, staleTime: STALE_TIME.realtime })
            .then((summary) => summary.unreadCount)
            .catch(() => null)
        : null;

      const page = unwrap(
        await api.GET("/api/v1/user/notifications", {
          params: { query: { page: pageNumber, size: PAGE_SIZE, openedAt } },
          signal,
        }),
      );

      if (unreadBefore !== null) {
        track("notification_list_viewed", { unread_count: unreadBefore });
      }

      return page;
    },
    getNextPageParam: (lastPage): NotificationPageParam | undefined => {
      const page = getNextPageParam(lastPage);
      return page === undefined ? undefined : { page, openedAt: lastPage.openedAt };
    },
    select: (data): NotificationItem[] =>
      flattenPages(
        data.pages,
        (page) => page.content.map(toNotificationItem),
        (item) => item.id,
      ),
  });
}

type NotificationListData = InfiniteData<
  components["schemas"]["NotificationPageResponse"],
  NotificationPageParam
>;

/** 목록 캐시(모든 페이지)에서 알림 하나의 읽음 값만 바꾼다. 목록이 없으면 undefined */
function setNotificationRead(
  queryClient: QueryClient,
  notificationId: number,
  read: boolean,
): NotificationListData | undefined {
  return queryClient.setQueryData<NotificationListData>(
    notificationKeys.list(),
    (list) =>
      list && {
        ...list,
        pages: list.pages.map((page) => ({
          ...page,
          content: page.content.map((item) =>
            item.id === notificationId ? { ...item, read } : item,
          ),
        })),
      },
  );
}

/**
 * 알림 읽음 처리(API PATCH /user/notifications/{id}/read). 읽지 않은 알림을 열 때만 부른다.
 * 누르자마자 읽음으로 바꾸고(낙관적 업데이트), 실패하면 그 알림만 다시 안 읽음으로 되돌린다.
 */
export function useMarkNotificationReadMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (notificationId: number) =>
      unwrap(
        await api.PATCH("/api/v1/user/notifications/{notificationId}/read", {
          params: { path: { notificationId } },
        }),
      ),
    onMutate: async (notificationId) => {
      await queryClient.cancelQueries({ queryKey: notificationKeys.list() });
      setNotificationRead(queryClient, notificationId, true);
    },
    onError: (_error, notificationId) => {
      setNotificationRead(queryClient, notificationId, false);
    },
    onSuccess: async (_data, notificationId) => {
      const listKey = notificationKeys.list();
      await queryClient.cancelQueries({ queryKey: listKey });
      const updated = setNotificationRead(queryClient, notificationId, true);
      // 식단표로 이동했다 돌아온 사이 첫 페이지 요청이 시작됐다면 서버의 읽음 상태로 다시 받는다.
      if (!updated) void queryClient.refetchQueries({ queryKey: listKey, type: "active" });
      void queryClient.invalidateQueries({ queryKey: notificationKeys.summary() });
    },
  });
}
