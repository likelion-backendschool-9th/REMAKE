import { useState } from "react";

import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { FIRST_PAGE, flattenPages, getNextPageParam } from "@/api/paging";
import { useDebounce } from "@/hooks/useDebounce";

import { useUserListQueryState } from "../../_hooks/useUserListQueryState";
import {
  type AdminUser,
  parseUserSearch,
  type QuotaAdjustment,
  type UserFilter,
} from "../../_lib/users";
import {
  adjustUserQuota,
  type AdminUserDetail,
  adminUserKeys,
  type AdminUserPage,
  fetchAdminUserDetail,
  fetchAdminUserPage,
  toAdminUser,
  toAdminUserDetailFields,
} from "./api";

/**
 * 회원 목록. 전체·제재 중 필터와 회원 번호 정확히 일치 검색을 서버에 맡기고, 목록 끝에서 다음 페이지를 받는다.
 * enabled가 false면 요청하지 않는다(검색 값이 회원 번호가 아닐 때).
 */
function useAdminUserListQuery({
  filter,
  userId,
  enabled,
}: {
  filter: UserFilter;
  userId: number | undefined;
  enabled: boolean;
}) {
  const query = useInfiniteQuery({
    queryKey: adminUserKeys.list(filter, userId),
    enabled,
    initialPageParam: FIRST_PAGE,
    queryFn: ({ pageParam }): Promise<AdminUserPage> =>
      fetchAdminUserPage({ filter, userId, page: pageParam }),
    getNextPageParam,
  });

  return {
    query,
    /** 첫 페이지도 못 받았을 때만 실패로 본다(다음 페이지 실패는 LoadMore가 처리) */
    isError: query.isError && !query.data,
    /** 불러오는 중이면 undefined(표가 줄 자리를 보인다) */
    users: query.data
      ? flattenPages(
          query.data.pages,
          (page) => page.content,
          (user) => user.userId,
        ).map(toAdminUser)
      : undefined,
  };
}

/** 회원 상세. 회원 번호가 없으면 요청하지 않는다 */
function useAdminUserDetailQuery(userId: number | undefined) {
  return useQuery({
    queryKey: adminUserKeys.detail(userId),
    enabled: userId !== undefined,
    queryFn: () => fetchAdminUserDetail(userId ?? 0),
  });
}

/** 생성 횟수를 늘리거나 줄인다. 성공하면 상세의 보상 잔여 횟수를 응답 값으로 바꾸고 상세를 다시 받는다 */
function useAdjustQuotaMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: adjustUserQuota,
    onSuccess: (result, { userId }) => {
      queryClient.setQueryData<AdminUserDetail>(adminUserKeys.detail(userId), (detail) =>
        detail
          ? { ...detail, quota: { ...detail.quota, rewardRemaining: result.rewardRemaining } }
          : detail,
      );
      void queryClient.invalidateQueries({ queryKey: adminUserKeys.detail(userId) });
    },
    // 실패하면(예: 잔여 횟수가 먼저 바뀐 경우) 화면 값이 오래됐을 수 있으니 상세를 다시 받는다
    onError: (_error, { userId }) => {
      void queryClient.invalidateQueries({ queryKey: adminUserKeys.detail(userId) });
    },
  });
}

/**
 * 필터·검색(주소)으로 목록을 받고, 고른 회원의 상세(생성 횟수·제재 이력)만 따로 받아 그 행에 합친다.
 * 검색어는 입력이 멈춘 뒤 서버에 묻는다.
 */
export function useUserManagementScreen() {
  const { filter, userId } = useUserListQueryState();
  const debouncedUserId = useDebounce(userId);
  const search = parseUserSearch(debouncedUserId);
  // 회원 번호가 아니거나 범위를 벗어난 검색은 서버에 묻지 않는다(찾지 못한 것으로 보인다)
  const hasSearchTarget = search.kind === "all" || search.kind === "id";
  const list = useAdminUserListQuery({
    filter,
    userId: search.kind === "id" ? search.userId : undefined,
    enabled: hasSearchTarget,
  });
  const rows: AdminUser[] | undefined = hasSearchTarget ? list.users : [];

  const [selectedId, setSelectedId] = useState<number | undefined>(undefined);
  const selectedUser = rows?.find((row) => row.userId === selectedId) ?? rows?.[0];
  const detail = useAdminUserDetailQuery(selectedUser?.userId);
  const adjust = useAdjustQuotaMutation();

  // 선택한 회원 행에만 상세 값을 합친다. 상세를 받기 전에는 행만 보인다
  const users = rows?.map((row) =>
    row.userId === selectedUser?.userId && detail.data
      ? { ...row, ...toAdminUserDetailFields(detail.data) }
      : row,
  );

  return {
    users,
    selectedId: selectedUser?.userId,
    selectUser: setSelectedId,
    adjustQuota: (targetId: number, adjustment: QuotaAdjustment) =>
      adjust.mutateAsync({ userId: targetId, ...adjustment }),
    hasError: list.isError,
    retry: () => void list.query.refetch(),
    detailError: Boolean(selectedUser) && detail.isError,
    /** 검색 대상이 있을 때만 목록 끝에서 다음 페이지를 받는다 */
    loadMoreQuery: hasSearchTarget ? list.query : null,
  };
}
