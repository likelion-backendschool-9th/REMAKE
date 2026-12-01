// 사용자 관리 API 조회(목록·상세)와 생성 횟수 조정. 화면이 같이 쓰도록 여기 둔다(blueprint §5 queryKey 위치).
// 응답을 화면 모양(_lib/users.ts)으로 바꾼다. 서버에 없는 값은 만들지 않는다: 이메일·소셜 ID, 구독 기간.

import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { api, unwrap } from "@/lib/api/client";
import { FIRST_PAGE, flattenPages, getNextPageParam, PAGE_SIZE } from "@/lib/api/paging";
import type { components } from "@/lib/api/schema";

import type { AdminUser, CurrentSanction, UserFilter, UserSanction } from "./users";

type AdminUserSummary = components["schemas"]["AdminUserSummary"];
type AdminUserPage = components["schemas"]["AdminUserPage"];
type AdminUserDetail = components["schemas"]["AdminUserDetail"];
type AdminUserSanction = components["schemas"]["AdminUserSanction"];

export type QuotaAdjustment = { delta: number; reason: string };

export const adminUserKeys = {
  all: ["admin", "users"] as const,
  list: (filter: UserFilter, userId: number | undefined) =>
    ["admin", "users", "list", filter, userId ?? null] as const,
  detail: (userId: number | undefined) => ["admin", "users", "detail", userId ?? null] as const,
};

/**
 * 회원 목록. 전체·제재 중 필터와 회원 번호 정확히 일치 검색을 서버에 맡기고, 목록 끝에서 다음 페이지를 받는다.
 * enabled가 false면 요청하지 않는다(검색 값이 회원 번호가 아닐 때).
 */
export function useAdminUserListQuery({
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
    queryFn: async ({ pageParam }): Promise<AdminUserPage> =>
      unwrap(
        await api.GET("/api/v1/admin/users", {
          params: { query: { filter, userId, page: pageParam, size: PAGE_SIZE } },
        }),
      ),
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
export function useAdminUserDetailQuery(userId: number | undefined) {
  return useQuery({
    queryKey: adminUserKeys.detail(userId),
    enabled: userId !== undefined,
    queryFn: async (): Promise<AdminUserDetail> =>
      unwrap(
        await api.GET("/api/v1/admin/users/{userId}", {
          params: { path: { userId: userId ?? 0 } },
        }),
      ),
  });
}

/**
 * 생성 횟수를 늘리거나 줄인다. 성공하면 상세의 보상 잔여 횟수를 응답 값으로 바꾸고 상세를 다시 받는다.
 * 사유는 서버가 공백을 허용하지 않는다. 화면은 입력 칸에서 먼저 막는다.
 */
export function useAdjustQuotaMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ userId, delta, reason }: QuotaAdjustment & { userId: number }) =>
      unwrap(
        await api.POST("/api/v1/admin/users/{userId}/generation-quota-adjustments", {
          params: { path: { userId } },
          body: { delta, reason },
        }),
      ),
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

/** 상세 응답으로 채울 값. 목록 행에 합쳐 선택한 회원 화면을 만든다 */
export type AdminUserDetailFields = Pick<AdminUser, "quota" | "currentSanction" | "sanctions">;

export function toAdminUserDetailFields(detail: AdminUserDetail): AdminUserDetailFields {
  const { quota, currentSanction, sanctions } = detail;
  return {
    quota: {
      todayRemaining: quota.todayRemaining,
      rewardRemaining: quota.rewardRemaining,
      blocked: quota.blocked,
    },
    // 현재 제재가 없으면 서버가 null을 준다(타입에는 드러나지 않는다)
    currentSanction: currentSanction
      ? toCurrentSanction(currentSanction.level, currentSanction.type, currentSanction.endsAt)
      : undefined,
    sanctions: sanctions.map(toUserSanction),
  };
}

function toAdminUser(summary: AdminUserSummary): AdminUser {
  const { sanction } = summary;
  return {
    userId: summary.userId,
    provider: summary.provider as AdminUser["provider"],
    joinedAt: summary.joinedAt,
    plan: summary.plan as AdminUser["plan"],
    violationCount: summary.violationCount,
    deletedAt: summary.deletedAt ?? undefined,
    // 목록의 제재는 지금 유효한 제재 중 가장 높은 단계다. 없으면 서버가 null을 준다
    currentSanction: sanction
      ? toCurrentSanction(undefined, sanction.type, sanction.endsAt)
      : undefined,
  };
}

/**
 * 서버 제재 타입 → 화면 제재 종류. SHARE_BAN은 공유 정지.
 * ACCOUNT_BAN은 종료 시각이 있으면 계정 정지(3차), 없으면 영구 계정 정지(4차)다.
 */
function toSanctionType(type: string, endsAt: string | null | undefined): UserSanction["type"] {
  if (type === "SHARE_BAN") return "SHARING";
  return endsAt ? "ACCOUNT" : "PERMANENT";
}

function toCurrentSanction(
  level: number | undefined,
  type: string,
  endsAt: string | null | undefined,
): CurrentSanction {
  return {
    level,
    type: toSanctionType(type, endsAt),
    endsAt: endsAt ?? undefined,
  };
}

function toUserSanction(sanction: AdminUserSanction): UserSanction {
  return {
    level: sanction.level,
    type: toSanctionType(sanction.type, sanction.endsAt),
    startsAt: sanction.startsAt,
    endsAt: sanction.endsAt ?? undefined,
    sharedRecipeTitle: sanction.sharedRecipeTitle,
  };
}
