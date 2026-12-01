import { isApiError } from "@/lib/api/errors";
import { getErrorMessage } from "@/lib/error-messages";
import {
  HIDDEN_SHARED_RECIPE_MESSAGE,
  isHiddenSharedRecipeError,
} from "@/lib/queries/shared-recipe-access";

/** 영수증의 10MB 안내와 구분하는 공유 사진 제한(#174). */
export function getSharedErrorMessage(error: unknown): string {
  if (isHiddenSharedRecipeError(error)) return HIDDEN_SHARED_RECIPE_MESSAGE;
  return isApiError(error) && error.code === "FILE_TOO_LARGE"
    ? "사진은 5MiB 이하로 올려 주세요"
    : getErrorMessage(error);
}
