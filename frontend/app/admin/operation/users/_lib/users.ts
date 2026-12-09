export type UserFilter = "ALL" | "SANCTIONED";

export type UserSanction = {
  level: number;
  type: "SHARING" | "ACCOUNT" | "PERMANENT";
  startsAt: string;
  endsAt?: string;
  sharedRecipeTitle: string;
};

/** 목록 응답에는 level이 없어서 level은 상세에서만 채워진다 */
export type CurrentSanction = Pick<UserSanction, "type"> & { level?: number; endsAt?: string };

export type UserQuota = { todayRemaining: number; rewardRemaining: number; blocked: boolean };

/** 생성 횟수 조정 값. delta가 양수면 늘리고 음수면 줄인다. 사유는 조정 이력에 남는다 */
export type QuotaAdjustment = { delta: number; reason: string };

/**
 * 마크업용 표시 모델. 목록 행은 목록 응답으로 만들고, 선택한 회원은 상세 응답(quota·sanctions)을 합쳐 채운다.
 * quota·sanctions는 상세를 받기 전에는 없다.
 */
export type AdminUser = {
  userId: number;
  provider: keyof typeof PROVIDER_LABELS;
  joinedAt: string;
  plan: "BASIC" | "PREMIUM";
  violationCount: number;
  deletedAt?: string;
  quota?: UserQuota;
  currentSanction?: CurrentSanction;
  sanctions?: UserSanction[];
};

/** 검색 칸의 값을 서버 조건으로 바꾼 결과 */
export type UserSearch =
  | { kind: "all" }
  | { kind: "id"; userId: number }
  /** 숫자가 아님(예: 이름) */
  | { kind: "invalid" }
  /** 0 이하이거나 범위를 넘는 번호. 서버에 묻지 않고 찾지 못한 것으로 본다 */
  | { kind: "none" };

export const PROVIDER_LABELS = {
  KAKAO: "카카오",
  GOOGLE: "구글",
  NAVER: "네이버",
  TEST: "테스트",
} as const;

export function sanctionLabel(type: UserSanction["type"], isDetail = false) {
  if (type === "PERMANENT") return "계정 정지(영구)";
  if (type === "ACCOUNT") return "계정 정지";
  return isDetail ? "레시피 공유 정지" : "공유 정지";
}

/** 회원 번호 검색 칸 값 → 서버 조건. 앞의 #은 무시한다 */
export function parseUserSearch(value: string): UserSearch {
  const trimmed = value.trim().replace(/^#/, "");
  if (!trimmed) return { kind: "all" };
  if (!/^\d+$/.test(trimmed)) return { kind: "invalid" };
  const userId = Number(trimmed);
  if (!Number.isSafeInteger(userId) || userId <= 0) return { kind: "none" };
  return { kind: "id", userId };
}
