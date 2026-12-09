"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";

import { useQueryClient } from "@tanstack/react-query";

import { Button } from "@/components/Button/Button";
import { TextButton } from "@/components/TextButton/TextButton";
import { Toast } from "@/components/Toast/Toast";
import { TOAST_VISIBLE_MS, useTimedToast } from "@/hooks/useTimedToast";
import { isApiError } from "@/lib/api/errors";
import {
  ACCOUNT_DELETED_MESSAGE,
  deleteAccount,
  readDeletionCodeExpiresAt,
  requestDeletionCode,
} from "@/lib/auth/account-deletion";
import { LOGIN_PATH } from "@/lib/auth/login-redirect";
import { getErrorMessageByCode } from "@/lib/error-messages";
import { trackErrorShown } from "@/lib/events";
import { showFlashToast } from "@/lib/flash-toast";
import { replaceTab } from "@/lib/nav-transition";

import { QuestionLayout } from "../../../../_components/QuestionLayout/QuestionLayout";
import { CODE_LENGTH, DeletionCodeInput } from "../DeletionCodeInput/DeletionCodeInput";
import { formatCountdown, useCountdown } from "./useCountdown";

import styles from "./AccountDeletionContainer.module.css";

/** 인증번호 유효 시간 5분(정책). 피그마는 보낸 직후 04:59 */
const CODE_VALID_SECONDS = 299;
const EMPTY_DIGITS = Array.from({ length: CODE_LENGTH }, () => "");
/** ApiError가 아닌 실패(네트워크 등). 오류 문구 표에 없어 공통 문구가 나온다 */
const UNKNOWN_ERROR = "UNKNOWN_ERROR";
/** 미리보기에서 토스트를 프레임처럼 유지하는 시간. 실제 화면은 3초 */
const PREVIEW_TOAST_MS = 24 * 60 * 60 * 1000;

/** 서버가 준 만료 시각까지 남은 초. 기기 시계가 어긋나도 0~5분 안으로 둔다 */
function secondsUntil(expiresAtMs: number | null): number {
  if (expiresAtMs === null) return 0;
  return Math.min(CODE_VALID_SECONDS, Math.max(0, Math.ceil((expiresAtMs - Date.now()) / 1000)));
}

function errorCodeOf(error: unknown): string {
  return isApiError(error) ? error.code : UNKNOWN_ERROR;
}

type AccountDeletionContainerProps = {
  /** 처음 입력값. 미리보기용, 기본 빈칸 */
  defaultDigits?: string[];
  /** 처음부터 포커스를 둘 칸. 미리보기용(p1.3.3-계정 삭제-포커스) */
  initialFocusIndex?: number;
  /** 처음부터 보일 오류 code. 미리보기용. 예: "DELETION_CODE_INVALID" */
  defaultErrorCode?: string;
  /** 미리보기: 오류 토스트를 내리지 않는다. 실제 화면은 3초 뒤 내려간다 */
  persistToast?: boolean;
  /** 실제 화면. API 9로 재전송하고 API 10으로 삭제한다. 미리보기(/dev)는 끈다 */
  live?: boolean;
};

/**
 * p1.3.3 계정 삭제 이메일 인증번호(카카오·구글 회원). 6자리를 다 넣어야 "계정 삭제"가 활성이 된다.
 * 틀림·만료·횟수 초과는 칸을 파랑(입력됨)으로 두고 오류 토스트로 알린다
 * (에러 정의서 11/22: 칸 아래 빨간 글자 대신 토스트. 피그마 토스트 프레임).
 * 상태: 빈칸 / 포커스 / 6자리(액티브) / 토스트(틀림·만료·횟수 초과).
 * 번호는 설정의 계정 삭제 모달이 API 9로 보낸 뒤 이 화면으로 온다. 남은 시간은 그 응답의 expiresAt으로 센다(#98).
 * 주소로 바로 들어오면 보낸 번호가 없어 00:00이고 "재전송하기"로 받는다. 5번 틀리면 10분 동안 재전송·삭제가 막힌다(#442).
 * 삭제(API 10)에 성공하면 서버가 로그인 쿠키를 지운다. 쿼리 캐시를 비우고 "계정을 삭제했습니다" 토스트와 함께 로그인 화면으로 간다.
 */
export function AccountDeletionContainer({
  defaultDigits = EMPTY_DIGITS,
  initialFocusIndex,
  defaultErrorCode,
  persistToast = false,
  live = false,
}: AccountDeletionContainerProps) {
  const router = useRouter();
  const queryClient = useQueryClient();
  const [digits, setDigits] = useState(defaultDigits);
  const [isResending, setIsResending] = useState(false);
  const [isDeleting, setIsDeleting] = useState(false);
  // 오류 토스트: 아래에서 올라와 3초 뒤 내려가며 사라진다. 미리보기는 프레임을 유지한다
  const toast = useTimedToast<string>(
    defaultErrorCode ?? null,
    persistToast ? PREVIEW_TOAST_MS : TOAST_VISIBLE_MS,
  );
  const { seconds, restart } = useCountdown(CODE_VALID_SECONDS);
  const isComplete = digits.every((digit) => digit !== "");

  // 설정에서 보낸 번호의 만료 시각으로 맞춘다(서버 렌더링에는 저장소가 없어 화면에 붙은 뒤 읽는다)
  useEffect(() => {
    if (live) restart(secondsUntil(readDeletionCodeExpiresAt()));
  }, [live, restart]);

  const showError = (error: unknown) => {
    trackErrorShown(error);
    toast.show(errorCodeOf(error));
  };

  const handleChange = (next: string[]) => {
    setDigits(next);
    toast.dismiss();
  };

  const handleResend = async () => {
    if (!live) {
      setDigits(EMPTY_DIGITS);
      toast.dismiss();
      restart(CODE_VALID_SECONDS);
      return;
    }
    if (isResending || isDeleting) return;
    setIsResending(true);
    try {
      const expiresAt = await requestDeletionCode();
      setDigits(EMPTY_DIGITS);
      toast.dismiss();
      restart(secondsUntil(expiresAt));
    } catch (error) {
      // DELETION_CODE_LOCKED(5번 틀린 뒤 10분), ACCOUNT_EMAIL_MISSING 등
      showError(error);
    } finally {
      setIsResending(false);
    }
  };

  const handleDelete = async () => {
    if (!live || isDeleting || isResending) return;
    setIsDeleting(true);
    try {
      await deleteAccount({ method: "EMAIL_CODE", code: digits.join("") });
    } catch (error) {
      setIsDeleting(false);
      // DELETION_CODE_INVALID(남은 횟수)·EXPIRED·LOCKED는 칸 색을 바꾸지 않고 토스트로 알린다
      showError(error);
      return;
    }
    // 지운 계정의 화면 값이 남지 않게 캐시를 비우고, 뒤로 가기로 돌아오지 않게 바꿔 끼운다
    queryClient.clear();
    showFlashToast(ACCOUNT_DELETED_MESSAGE, "success", LOGIN_PATH);
    replaceTab(router, LOGIN_PATH);
  };

  return (
    <>
      <QuestionLayout
        title="계정 삭제를 위해 인증번호를 전송했어요"
        description="인증번호 6자리를 이메일로 전송했어요"
        footer={
          <Button
            tone="danger"
            disabled={!isComplete}
            // 성공하면 로그인 화면으로 옮겨 갈 때까지 다시 누르지 못하게 한다
            isLoading={isDeleting}
            onClick={() => void handleDelete()}
          >
            계정 삭제
          </Button>
        }
      >
        <div className={styles.body}>
          <DeletionCodeInput
            digits={digits}
            onChange={handleChange}
            focusIndex={initialFocusIndex}
          />
          <div className={styles.resend}>
            <p className={styles.timer}>
              <span className={styles.srOnly}>남은 시간 </span>
              <time>{formatCountdown(seconds)}</time>
            </p>
            <TextButton
              tone="danger"
              className={styles.resendButton}
              disabled={isResending || isDeleting}
              onClick={() => void handleResend()}
            >
              재전송하기
            </TextButton>
          </div>
        </div>
      </QuestionLayout>

      {/* 문구를 바꿔 끼우면 읽히도록 항상 그려 두는 영역(blueprint §6.3) */}
      <div className={styles.toastArea} role="status" aria-live="polite">
        {toast.value && (
          <Toast variant="error" isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {getErrorMessageByCode(toast.value)}
          </Toast>
        )}
      </div>
    </>
  );
}
