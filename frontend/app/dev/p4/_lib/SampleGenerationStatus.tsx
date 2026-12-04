"use client";

import { ApiError } from "@/lib/api/errors";

import { RecipeGenerationStatus } from "../../../user/recipe/_components/RecipeGenerationStatus/RecipeGenerationStatus";

/**
 * 생성 중·실패·횟수 소진 미리보기(p4.1.3, #322). 오류 객체와 버튼 동작(아무 일 안 함)을 브라우저에서 만든다.
 * 서버에서 그리는 미리보기 목록은 함수·클래스 값을 클라이언트 컴포넌트로 넘길 수 없다
 */
export function SampleGenerationStatus({
  code,
  httpStatus = 500,
  canRetry = false,
  canEnableSupplement = false,
  isPremium = false,
}: {
  /** 없으면 생성 중 */
  code?: string;
  httpStatus?: number;
  canRetry?: boolean;
  canEnableSupplement?: boolean;
  isPremium?: boolean;
}) {
  const noop = () => {};
  return (
    <RecipeGenerationStatus
      status={code ? "error" : "loading"}
      error={code ? new ApiError({ code, status: httpStatus }) : undefined}
      onRetry={canRetry ? noop : undefined}
      onEnableSupplementAndRetry={canEnableSupplement ? noop : undefined}
      onBack={noop}
      isPremium={isPremium}
    />
  );
}
