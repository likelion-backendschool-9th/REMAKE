"use client";

import { useId } from "react";
import Image from "next/image";
import Link from "next/link";

import { SocialLoginButton } from "@/components/SocialLoginButton/SocialLoginButton";
import { Toast } from "@/components/Toast/Toast";
import { SOCIAL_PROVIDERS } from "@/lib/auth/oauth";
import { PRIVACY_POLICY_PATH, TERMS_OF_SERVICE_PATH } from "@/lib/legal/paths";
import { PRIVACY_POLICY } from "@/lib/legal/privacy-policy";
import { TERMS_OF_SERVICE } from "@/lib/legal/terms-of-service";

import { type LoginContainerOptions, useLoginContainer } from "./hook";

import styles from "./loginContainer.module.css";

/**
 * p1 로그인 화면. 화면 가운데에 로고, 소셜 로그인 버튼(최근 로그인 말풍선), 약관 링크.
 * 버튼을 누르면 그 제공자 인증 화면으로 가고, 돌아오는 화면(/public/auth/callback/{provider})이 로그인한다(#95).
 * 인증 취소·실패는 이 화면으로 돌아와 오류 토스트가 뜬다.
 * 계정 정지(#548)는 ?suspended=1 또는 OAuth 콜백 flash로 같은 안내 토스트를 띄운다.
 * 이용약관·개인정보 처리방침은 공개 페이지로 연다(구글 로그인 동의 화면에 그 주소를 넣는다).
 * 그 아래에 로그인하면 이용약관에 동의한 것으로 본다는 안내 한 줄을 둔다(#241).
 * 상태: 기본 / 최근 로그인(p1-로그인-최근 로그인) / 로그인 실패 토스트.
 */
export function LoginContainer(options: LoginContainerOptions) {
  const bubbleId = useId();
  const { recent, toast, handleLogin } = useLoginContainer(options);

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
          {/* 별도 동의 화면 없이 소셜 로그인 = 이용약관 동의(11/24 약관 결정, 피그마 5777:2510) */}
          <p className={styles.notice}>로그인하면 이용약관에 동의한 것으로 간주돼요</p>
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
