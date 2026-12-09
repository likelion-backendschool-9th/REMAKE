import { useState } from "react";

import { useInfiniteQuery } from "@tanstack/react-query";

import { useDebounce } from "@/hooks/useDebounce";

import { adminMonitoringKeys } from "../../../_api/monitoring";
import { useEventLogQuery } from "../../_hooks/useEventLogQuery";
import type { EventLogItem, EventSource } from "../../_lib/event-log";
import { fetchAdminEventsPage } from "./api";

export type EventLogContainerOptions = {
  /** 이벤트 목록(최근 순). 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  events?: EventLogItem[];
  /** 불러오기 실패(a0-불러오기 실패와 같은 방식) */
  hasError?: boolean;
  /** 처음 검색어(이벤트 이름) */
  initialEventName?: string;
};

function useAdminEventsQuery(input: {
  name: string;
  userId: string;
  sources: EventSource[];
  excludeSeed: boolean;
  enabled: boolean;
}) {
  const source = input.sources.length === 1 ? input.sources[0] : undefined;
  const userId = input.userId === "" ? undefined : Number(input.userId);
  return useInfiniteQuery({
    queryKey: adminMonitoringKeys.events(
      input.name,
      userId ?? "",
      source ?? "ALL",
      input.excludeSeed,
    ),
    enabled:
      input.enabled &&
      input.sources.length > 0 &&
      (userId === undefined || Number.isInteger(userId)),
    initialPageParam: 0,
    queryFn: ({ pageParam }) =>
      fetchAdminEventsPage({
        name: input.name,
        userId,
        source,
        excludeSeed: input.excludeSeed,
        page: pageParam,
      }),
    getNextPageParam: (last) => (last.hasNext ? last.page + 1 : undefined),
  });
}

/** 검색 조건(주소)·입력 멈춤 뒤 조회·고른 줄·더 보기 */
export function useEventLogContainer({
  events,
  hasError = false,
  initialEventName = "",
}: EventLogContainerOptions) {
  // 검색 조건은 주소에 두고(새로고침·주소 공유해도 유지), 고른 줄만 화면 상태로 둔다
  const {
    eventName,
    userId,
    sources,
    excludeSeed,
    setEventName,
    setUserId,
    toggleSource,
    setExcludeSeed,
  } = useEventLogQuery(initialEventName);
  const debouncedEventName = useDebounce(eventName);
  const debouncedUserId = useDebounce(userId);
  const remote = useAdminEventsQuery({
    name: debouncedEventName,
    userId: debouncedUserId,
    sources,
    excludeSeed,
    enabled: events === undefined && !hasError,
  });
  const rows =
    events ?? (sources.length === 0 ? [] : remote.data?.pages.flatMap((page) => page.items));
  const failed = hasError || (sources.length > 0 && remote.isError);
  const [selectedId, setSelectedId] = useState<number | null>(null);

  // 고른 줄이 없으면 맨 위(가장 최근) 이벤트를 자세히 보인다
  const selected = rows?.find((item) => item.id === selectedId) ?? rows?.[0];

  return {
    eventName,
    userId,
    sources,
    excludeSeed,
    setEventName,
    setUserId,
    toggleSource,
    setExcludeSeed,
    rows,
    failed,
    retry: () => void remote.refetch(),
    selected,
    setSelectedId,
    hasMore: events === undefined && remote.hasNextPage,
    isLoadingMore: remote.isFetchingNextPage,
    loadMore: () => void remote.fetchNextPage(),
  };
}
