// 사용자 관리 API 조회(목록·상세)와 생성 횟수 조정.
// 응답을 화면 모양(_lib/users.ts)으로 바꾼다. 서버에 없는 값은 만들지 않는다: 이메일·소셜 ID, 구독 기간.

import { api, unwrap } from "@/api/client";
import { PAGE_SIZE } from "@/api/paging";
import type { components } from "@/api/schema";

import type {
  AdminUser,
  CurrentSanction,
  QuotaAdjustment,
  UserFilter,
  UserSanction,
} from "../../_lib/users";

type AdminUserSummary = components["schemas"]["AdminUserSummary"];
export type AdminUserPage = components["schemas"]["AdminUserPage"];
export type AdminUserDetail = components["schemas"]["AdminUserDetail"];
type AdminUserSanction = components["schemas"]["AdminUserSanction"];

export const adminUserKeys = {
  all: ["admin", "users"] as const,
  list: (filter: UserFilter, userId: number | undefined) =>
    ["admin", "users", "list", filter, userId ?? null] as const,
  detail: (userId: number | undefined) => ["admin", "users", "detail", userId ?? null] as const,
};

/** 회원 목록 한 페이지. 전체·제재 중 필터와 회원 번호 정확히 일치 검색은 서버가 한다 */
export async function fetchAdminUserPage({
  filter,
  userId,
  page,
}: {
  filter: UserFilter;
  userId: number | undefined;
  page: number;
}): Promise<AdminUserPage> {
  return unwrap(
    await api.GET("/api/v1/admin/users", {
      params: { query: { filter, userId, page, size: PAGE_SIZE } },
    }),
  );
}

/** 회원 상세(생성 횟수·제재 이력) */
export async function fetchAdminUserDetail(userId: number): Promise<AdminUserDetail> {
  return unwrap(
    await api.GET("/api/v1/admin/users/{userId}", {
      params: { path: { userId } },
    }),
  );
}

/** 생성 횟수를 늘리거나 줄인다. 사유는 서버가 공백을 허용하지 않는다(화면은 입력 칸에서 먼저 막는다) */
export async function adjustUserQuota({
  userId,
  delta,
  reason,
}: QuotaAdjustment & { userId: number }) {
  return unwrap(
    await api.POST("/api/v1/admin/users/{userId}/generation-quota-adjustments", {
      params: { path: { userId } },
      body: { delta, reason },
    }),
  );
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

export function toAdminUser(summary: AdminUserSummary): AdminUser {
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
