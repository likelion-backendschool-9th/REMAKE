import { useCallback, useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";

import { useQueryClient } from "@tanstack/react-query";

import { isApiError } from "@/api/errors";
import { TOAST_VISIBLE_MS, useTimedToast } from "@/hooks/useTimedToast";
import {
  ACCOUNT_DELETED_MESSAGE,
  deleteAccount,
  readDeletionCodeExpiresAt,
  requestDeletionCode,
} from "@/lib/auth/account-deletion";
import { LOGIN_PATH } from "@/lib/auth/login-redirect";
import { trackErrorShown } from "@/lib/events";
import { showFlashToast } from "@/lib/flash-toast";
import { replaceTab } from "@/lib/nav-transition";

import { CODE_LENGTH } from "../DeletionCodeInput/DeletionCodeInput";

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

/** 지금부터 seconds 뒤의 시각(ms) */
function deadlineAfter(seconds: number): number {
  return Date.now() + seconds * 1000;
}

function secondsLeft(deadline: number): number {
  return Math.max(0, Math.ceil((deadline - Date.now()) / 1000));
}

/** 299 → "04:59" */
function formatCountdown(seconds: number): string {
  const minutes = Math.floor(seconds / 60);
  const rest = seconds % 60;
  return `${String(minutes).padStart(2, "0")}:${String(rest).padStart(2, "0")}`;
}

/**
 * 초 단위로 줄어드는 남은 시간. restart()로 처음부터 다시 센다. 0에서 멈춘다.
 * 만료 시각을 기준으로 계산해서, 백그라운드 탭·절전으로 타이머가 늦게 불려도 시간이 틀어지지 않는다.
 * 실제 화면은 API 9 응답의 expiresAt까지 남은 초로 restart()한다.
 */
function useCountdown(initialSeconds: number) {
  const [seconds, setSeconds] = useState(initialSeconds);
  // 다시 셀 때마다 1씩 올려 effect를 다시 돌린다. 만료 시각은 effect 안에서 정한다(서버 렌더링에서 Date.now()를 쓰지 않음)
  const [round, setRound] = useState(0);
  const durationRef = useRef(initialSeconds);

  useEffect(() => {
    const deadline = deadlineAfter(durationRef.current);
    const tick = () => {
      const left = secondsLeft(deadline);
      setSeconds(left);
      return left;
    };
    const timer = window.setInterval(() => {
      if (tick() === 0) window.clearInterval(timer);
    }, 250);
    // 탭으로 돌아오면 바로 맞춘다
    const handleVisible = () => {
      if (document.visibilityState === "visible") tick();
    };
    document.addEventListener("visibilitychange", handleVisible);
    return () => {
      window.clearInterval(timer);
      document.removeEventListener("visibilitychange", handleVisible);
    };
  }, [round]);

  const restart = useCallback((nextSeconds: number) => {
    durationRef.current = nextSeconds;
    setSeconds(nextSeconds);
    setRound((prev) => prev + 1);
  }, []);

  return { seconds, restart };
}

export type AccountDeletionContainerOptions = {
  /** 처음 입력값. 미리보기용, 기본 빈칸 */
  defaultDigits?: string[];
  /** 처음부터 보일 오류 code. 미리보기용. 예: "DELETION_CODE_INVALID" */
  defaultErrorCode?: string;
  /** 미리보기: 오류 토스트를 내리지 않는다. 실제 화면은 3초 뒤 내려간다 */
  persistToast?: boolean;
  /** 실제 화면. API 9로 재전송하고 API 10으로 삭제한다. 미리보기(/dev)는 끈다 */
  live?: boolean;
};

/**
 * 인증번호 입력·남은 시간·재전송(API 9)·삭제(API 10)와 오류 토스트(code).
 * 남은 시간은 설정에서 보낸 API 9 응답의 expiresAt으로 센다(#98). 주소로 바로 들어오면 보낸 번호가 없어 00:00이다.
 * 삭제에 성공하면 쿼리 캐시를 비우고 "계정을 삭제했습니다" 토스트와 함께 로그인 화면으로 간다.
 */
export function useAccountDeletionContainer({
  defaultDigits = EMPTY_DIGITS,
  defaultErrorCode,
  persistToast = false,
  live = false,
}: AccountDeletionContainerOptions) {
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

  const changeDigits = (next: string[]) => {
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

  return {
    digits,
    changeDigits,
    isComplete,
    /** 남은 시간 "04:59" */
    countdown: formatCountdown(seconds),
    isResending,
    isDeleting,
    resend: () => void handleResend(),
    remove: () => void handleDelete(),
    /** 값은 오류 code. 문구는 화면에서 바꾼다 */
    toast,
  };
}
