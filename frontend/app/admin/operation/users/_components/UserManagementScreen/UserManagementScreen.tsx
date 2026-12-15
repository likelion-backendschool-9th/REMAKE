"use client";

import { LoadMore } from "@/components/LoadMore/LoadMore";

import { UserManagementContainer } from "../UserManagementContainer/UserManagementContainer";
import { useUserManagementScreen } from "./hook";

/**
 * a5 사용자 관리를 API에 연결한다. 필터·검색은 주소에 두고, 검색어는 입력이 멈춘 뒤 서버에 묻는다.
 * 목록은 서버 필터·검색 결과를 그대로 쓰고, 고른 회원의 상세(생성 횟수·제재 이력)만 따로 받는다.
 */
export function UserManagementScreen() {
  const {
    users,
    selectedId,
    selectUser,
    adjustQuota,
    hasError,
    retry,
    detailError,
    loadMoreQuery,
  } = useUserManagementScreen();

  return (
    <UserManagementContainer
      users={users}
      isServerFiltered
      selectedId={selectedId}
      onSelectUser={selectUser}
      onAdjust={adjustQuota}
      hasError={hasError}
      onRetry={retry}
      detailError={detailError}
      footer={
        loadMoreQuery ? (
          <LoadMore query={loadMoreQuery} errorMessage="사용자 목록을 더 불러오지 못했어요" />
        ) : null
      }
    />
  );
}
