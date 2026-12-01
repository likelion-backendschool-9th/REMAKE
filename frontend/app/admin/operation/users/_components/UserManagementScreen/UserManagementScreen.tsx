"use client";

import { useState } from "react";

import { LoadMore } from "@/components/LoadMore/LoadMore";
import { useDebounce } from "@/hooks/useDebounce";

import { useUserListQueryState } from "../../_hooks/useUserListQueryState";
import {
  toAdminUserDetailFields,
  useAdjustQuotaMutation,
  useAdminUserDetailQuery,
  useAdminUserListQuery,
} from "../../_lib/queries";
import { type AdminUser, parseUserSearch } from "../../_lib/users";
import { UserManagementContainer } from "../UserManagementContainer/UserManagementContainer";

/**
 * a5 사용자 관리를 API에 연결한다. 필터·검색은 주소에 두고, 검색어는 입력이 멈춘 뒤 서버에 묻는다.
 * 목록은 서버 필터·검색 결과를 그대로 쓰고, 고른 회원의 상세(생성 횟수·제재 이력)만 따로 받는다.
 */
export function UserManagementScreen() {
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

  return (
    <UserManagementContainer
      users={users}
      isServerFiltered
      selectedId={selectedUser?.userId}
      onSelectUser={setSelectedId}
      onAdjust={(targetId, adjustment) => adjust.mutateAsync({ userId: targetId, ...adjustment })}
      hasError={list.isError}
      onRetry={() => void list.query.refetch()}
      detailError={Boolean(selectedUser) && detail.isError}
      footer={
        hasSearchTarget ? (
          <LoadMore query={list.query} errorMessage="사용자 목록을 더 불러오지 못했어요" />
        ) : null
      }
    />
  );
}
