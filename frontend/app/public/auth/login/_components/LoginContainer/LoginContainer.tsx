"use client";

import { useEffect, useId, useSyncExternalStore } from "react";
import Image from "next/image";
import Link from "next/link";

import { SocialLoginButton } from "@/components/SocialLoginButton/SocialLoginButton";
import { Toast } from "@/components/Toast/Toast";
import { useTimedToast } from "@/hooks/useTimedToast";
import {
  LOGIN_PATH,
  readNextPath,
  readSuspendedNotice,
  SUSPENDED_PARAM,
} from "@/lib/auth/login-redirect";
import { SOCIAL_PROVIDERS, type SocialProvider } from "@/lib/auth/oauth";
import { getRecentProvider, subscribeRecentProvider } from "@/lib/auth/recent-provider";
import { getErrorMessageByCode } from "@/lib/error-messages";
import { track } from "@/lib/events";
import { subscribeFlashToast, takeFlashToast } from "@/lib/flash-toast";
import { PRIVACY_POLICY_PATH, TERMS_OF_SERVICE_PATH } from "@/lib/legal/paths";
import { PRIVACY_POLICY } from "@/lib/legal/privacy-policy";
import { TERMS_OF_SERVICE } from "@/lib/legal/terms-of-service";

import { startSocialLogin } from "../../../_lib/social-auth";

import styles from "./LoginContainer.module.css";

type LoginToast = {
  message: string;
  variant: "default" | "success" | "error";
};

type LoginContainerProps = {
  /** 최근 로그인 제공자. 기본(undefined)은 기기에 저장된 값을 읽는다. 미리보기에서 상태를 정할 때 넘긴다 */
  recentProvider?: SocialProvider | null;
};

/**
 * p1 로그인 화면. 화면 가운데에 로고, 소셜 로그인 버튼(최근 로그인 말풍선), 약관 링크.
 * 버튼을 누르면 그 제공자 인증 화면으로 가고, 돌아오는 화면(/public/auth/callback/{provider})이 로그인한다(#95).
 * 인증 취소·실패는 이 화면으로 돌아와 오류 토스트가 뜬다.
 * 계정 정지(#548)는 ?suspended=1 또는 OAuth 콜백 flash로 같은 안내 토스트를 띄운다.
 * 이용 약관·개인정보 처리방침은 공개 페이지로 연다(구글 로그인 동의 화면에 그 주소를 넣는다).
 * 그 아래에 로그인하면 이용 약관에 동의한 것으로 본다는 안내 한 줄을 둔다(#241).
 * 상태: 기본 / 최근 로그인(p1-로그인-최근 로그인) / 로그인 실패 토스트.
 */
export function LoginContainer({ recentProvider }: LoginContainerProps) {
  const bubbleId = useId();
  // 서버 렌더링에서는 말풍선 없이 그리고, 브라우저에서 저장된 값을 읽는다
  const storedRecent = useSyncExternalStore(subscribeRecentProvider, getRecentProvider, () => null);
  const recent = recentProvider === undefined ? storedRecent : recentProvider;
  const toast = useTimedToast<LoginToast>();
  const { show } = toast;

  // 돌아오는 화면이 남긴 토스트를 띄운다. 실패(취소·인증 실패·정지 계정 등)와 계정 삭제 성공(#98)
  useEffect(() => {
    const showPending = () => {
      const pending = takeFlashToast(LOGIN_PATH);
      if (pending) show({ message: pending.message, variant: pending.variant });
    };
    showPending();
    return subscribeFlashToast(showPending);
  }, [show]);

  // 보호 API·refresh가 ACCOUNT_SUSPENDED로 보낸 ?suspended=1 안내(#548). 주소에서 빼 새로고침 때 반복되지 않게 한다
  useEffect(() => {
    if (!readSuspendedNotice(window.location.search)) return;
    show({ message: getErrorMessageByCode("ACCOUNT_SUSPENDED"), variant: "error" });
    const params = new URLSearchParams(window.location.search);
    params.delete(SUSPENDED_PARAM);
    const qs = params.toString();
    window.history.replaceState(null, "", qs ? `${LOGIN_PATH}?${qs}` : LOGIN_PATH);
  }, [show]);

  const handleLogin = (provider: SocialProvider) => {
    // E08: 버튼을 누른 때. 로그인 전이라 이 탭에 쌓아 두고 로그인 뒤 보낸다
    track("login_started", { provider, is_recent_provider: recent === provider });
    const url = startSocialLogin(provider, readNextPath(window.location.search));
    if (!url) {
      // 앱 키가 빠진 배포(설정 실수)이거나 저장소를 못 쓰는 브라우저
      show({ message: getErrorMessageByCode("OAUTH_FAILED"), variant: "error" });
      return;
    }
    window.location.assign(url);
  };

  return (
    <main className={styles.main}>
      <div className={styles.content}>
        <h1 className={styles.logo}>
          <Image src="/images/logo-mark.png" alt="" width={110} height={65} priority />
          REMAKE
        </h1>

        <div className={styles.buttons}>
          {SOCIAL_PROVIDERS.map((provider) => {
            const isRecent = recent === provider;
            return (
              <div key={provider} className={styles.item}>
                {isRecent && (
                  <span id={bubbleId} className={styles.bubble}>
                    최근 로그인
                  </span>
                )}
                <SocialLoginButton
                  provider={provider}
                  aria-describedby={isRecent ? bubbleId : undefined}
                  onClick={() => handleLogin(provider)}
                />
              </div>
            );
          })}
        </div>

        <div className={styles.links}>
          <Link href={TERMS_OF_SERVICE_PATH} className={styles.link}>
            {TERMS_OF_SERVICE.title}
          </Link>
          <Link href={PRIVACY_POLICY_PATH} className={styles.link}>
            {PRIVACY_POLICY.title}
          </Link>
          {/* 별도 동의 화면 없이 소셜 로그인 = 이용 약관 동의(11/24 약관 결정, 피그마 5777:2510) */}
          <p className={styles.notice}>로그인하면 이용 약관에 동의한 것으로 간주됩니다</p>
        </div>
      </div>

      {/* 문구를 바꿔 끼우면 읽히도록 항상 그려 두는 영역(blueprint §6.3) */}
      <div className={styles.toastArea} role="status" aria-live="polite">
        {toast.value && (
          <Toast variant={toast.value.variant} isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value.message}
          </Toast>
        )}
      </div>
    </main>
  );
}
