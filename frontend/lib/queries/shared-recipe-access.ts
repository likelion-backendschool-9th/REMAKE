import type { ApiError } from "@/lib/api/errors";
import { isApiError } from "@/lib/api/errors";

export const HIDDEN_SHARED_RECIPE_MESSAGE =
  "운영자가 숨긴 공유 글입니다. 이 글은 수정하거나 삭제할 수 없습니다.";

/** 일반 FORBIDDEN(운영자 권한 등)을 숨김 글로 추정하지 않는다. */
export function isHiddenSharedRecipeError(error: unknown): error is ApiError {
  return (
    isApiError(error) &&
    error.status === 403 &&
    error.code === "FORBIDDEN" &&
    error.details.status === "HIDDEN" &&
    error.details.canEdit === false &&
    error.details.canDelete === false
  );
}

export function isUnavailableSharedRecipeError(error: unknown): error is ApiError {
  return isApiError(error) && error.status === 404 && error.code === "SHARED_RECIPE_NOT_FOUND";
}

/** 접근 거절 상태는 내용 없는 값으로 캐시한다. 이전 성공 응답을 함께 보존하지 않는다. */
export type SharedRecipeAccess<T> =
  { state: "visible"; recipe: T } | { state: "hidden" | "unavailable"; error: ApiError };

export function deniedSharedRecipeAccess(
  error: unknown,
): Exclude<SharedRecipeAccess<never>, { state: "visible" }> | null {
  if (isHiddenSharedRecipeError(error)) return { state: "hidden", error };
  if (isUnavailableSharedRecipeError(error)) return { state: "unavailable", error };
  return null;
}
