import { useRef } from "react";

import {
  type InfiniteData,
  type QueryClient,
  useInfiniteQuery,
  useMutation,
  useQueryClient,
} from "@tanstack/react-query";

import { STALE_TIME } from "@/api/cache-policy";
import { notificationKeys, notificationSummaryOptions } from "@/api/notifications";
import { FIRST_PAGE, flattenPages, getNextPageParam } from "@/api/paging";
import { getErrorMessage } from "@/lib/error-messages";
import { track } from "@/lib/events";
import { showFlashToast } from "@/lib/flash-toast";

import { type NotificationItem, toNotificationItem } from "../../_lib/notifications";
import { fetchNotificationPage, markNotificationRead, type NotificationPageData } from "./api";

type NotificationPageParam = { page: number; openedAt?: string };
const initialPageParam: NotificationPageParam = { page: FIRST_PAGE };

/**
 * 알림 목록(API 44)을 페이지 단위로 받는다(20개씩, 공용 app/_api/paging.ts). 다음 페이지는 응답의 hasNext가 true일 때만 있다.
 * 다음 페이지는 첫 응답의 openedAt을 그대로 보내 같은 방문에 들어올 알림 범위를 유지한다.
 * 첫 페이지를 받을 때만 안 읽은 수를 조회하고(E68 unread_count) 열람 이벤트를 보낸다.
 * 화면을 열 때마다 새로 받는다(staleTime 0). 창 포커스·재연결로는 다시 받지 않는다(열람 이벤트가 화면 열림마다 한 번만 나가도록).
 * gcTime 0이라 화면을 나가면 캐시가 바로 지워져, 다시 열 때 쌓인 페이지를 전부 다시 받지 않고 첫 페이지만 받는다.
 * (resetQueries는 나갈 때 관찰자가 남은 채로 첫 페이지·E68을 한 번 더 보내므로 쓰지 않는다.)
 * select에서 flattenPages로 이어 붙이며, 페이지 사이에 목록이 밀려 같은 id가 다시 오면 처음 것만 남긴다.
 */
function useNotificationListQuery() {
  const queryClient = useQueryClient();

  return useInfiniteQuery({
    queryKey: notificationKeys.list(),
    initialPageParam,
    staleTime: STALE_TIME.realtime,
    gcTime: 0,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
    queryFn: async ({ pageParam, signal }) => {
      const isFirstPage = pageParam.page === FIRST_PAGE;

      // 요약을 못 받아도 목록은 보여 준다. 그때는 열람 이벤트를 보내지 않는다
      const unreadBefore = isFirstPage
        ? await queryClient
            .fetchQuery({ ...notificationSummaryOptions, staleTime: STALE_TIME.realtime })
            .then((summary) => summary.unreadCount)
            .catch(() => null)
        : null;

      const page = await fetchNotificationPage(pageParam, signal);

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

type NotificationListData = InfiniteData<NotificationPageData, NotificationPageParam>;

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
 * 알림 읽음 처리. 읽지 않은 알림을 열 때만 부른다.
 * 누르자마자 읽음으로 바꾸고(낙관적 업데이트), 실패하면 그 알림만 다시 안 읽음으로 되돌린다.
 */
function useMarkNotificationReadMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: markNotificationRead,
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

/**
 * 알림 화면 실제 연결: 목록(API 44)과 읽지 않은 알림 열기(읽음 처리, 같은 알림은 한 번에 한 번만).
 * 다음 페이지·재조회가 실패해도 캐시에 받은 목록이 있으면 그대로 둔다(data === undefined일 때만 오류 화면).
 */
export function useNotificationsScreen() {
  const query = useNotificationListQuery();
  const { mutateAsync: markRead } = useMarkNotificationReadMutation();
  const pending = useRef(new Set<number>());

  async function openUnreadNotification(id: number) {
    if (pending.current.has(id)) return;
    pending.current.add(id);
    try {
      await markRead(id);
    } catch {
      showFlashToast("알림을 읽음 처리하지 못했어요. 다시 시도해 주세요.", "error");
    } finally {
      pending.current.delete(id);
    }
  }

  return {
    /** 목록 끝의 LoadMore가 다음 페이지를 받는 데 쓴다 */
    query,
    notifications: query.data,
    isError: query.isError && query.data === undefined,
    errorMessage: getErrorMessage(query.error),
    retry: () => void query.refetch(),
    openUnread: openUnreadNotification,
  };
}
