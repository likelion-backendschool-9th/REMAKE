"use client";

import { useId, useSyncExternalStore } from "react";
import Image from "next/image";
import Link from "next/link";

import { SocialLoginButton } from "@/components/SocialLoginButton/SocialLoginButton";
import { PRIVACY_POLICY_PATH, TERMS_OF_SERVICE_PATH } from "@/lib/legal/paths";
import { PRIVACY_POLICY } from "@/lib/legal/privacy-policy";
import { TERMS_OF_SERVICE } from "@/lib/legal/terms-of-service";

import {
  getRecentProvider,
  SOCIAL_PROVIDERS,
  type SocialProvider,
  subscribeRecentProvider,
} from "../../_lib/recent-provider";

import styles from "./LoginContainer.module.css";

type LoginContainerProps = {
  /** 최근 로그인 제공자. 기본(undefined)은 기기에 저장된 값을 읽는다. 미리보기에서 상태를 정할 때 넘긴다 */
  recentProvider?: SocialProvider | null;
};

/**
 * p1 로그인 화면. 화면 가운데에 로고, 소셜 로그인 버튼(최근 로그인 말풍선), 약관 링크.
 * 이용 약관·개인정보 처리방침은 공개 페이지로 연다(구글 로그인 동의 화면에 그 주소를 넣는다).
 * 상태: 기본 / 최근 로그인(p1-로그인-최근 로그인).
 */
export function LoginContainer({ recentProvider }: LoginContainerProps) {
  const bubbleId = useId();
  // 서버 렌더링에서는 말풍선 없이 그리고, 브라우저에서 저장된 값을 읽는다
  const storedRecent = useSyncExternalStore(subscribeRecentProvider, getRecentProvider, () => null);
  const recent = recentProvider === undefined ? storedRecent : recentProvider;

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
                {/* TODO: 소셜 로그인 연동(제공자 인증 → callback → API 1)과 E08 login_started는 다음 작업에서 붙인다 */}
                <SocialLoginButton
                  provider={provider}
                  aria-describedby={isRecent ? bubbleId : undefined}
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
        </div>
      </div>
    </main>
  );
}
