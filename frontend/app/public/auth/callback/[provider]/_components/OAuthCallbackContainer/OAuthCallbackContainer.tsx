"use client";

import { useEffect } from "react";
import { useRouter } from "next/navigation";

import { useQueryClient } from "@tanstack/react-query";

import { Spinner } from "@/components/Spinner/Spinner";
import { ACCOUNT_DELETED_MESSAGE } from "@/lib/auth/account-deletion";
import { LOGIN_PATH, loginUrl } from "@/lib/auth/login-redirect";
import type { SocialProvider } from "@/lib/auth/oauth";
import { getErrorMessageByCode } from "@/lib/error-messages";
import { showFlashToast } from "@/lib/flash-toast";

import { completeSocialLogin, type SocialCallbackParams } from "../../../../_lib/social-auth";

import styles from "./OAuthCallbackContainer.module.css";

type OAuthCallbackContainerProps = {
  /** 주소의 제공자. kakao·naver·google이 아니면 null */
  provider?: SocialProvider | null;
  /** 인증 화면이 돌려준 code·state·error */
  callback?: SocialCallbackParams;
  /** true면 로그인 API를 부르고 이동한다. 값을 읽는 동안(Suspense)은 false로 가운데 로딩만 보인다 */
  live?: boolean;
};

/**
 * 소셜 인증에서 돌아온 화면(피그마 없음). 가운데 로딩을 보이며 로그인(API 1)하고 바로 다음 화면으로 바꿔 간다(뒤로 가기에 남지 않게 replace).
 * 성공: 온보딩 전이면 온보딩, 아니면 로그인 화면이 넘긴 원래 주소(?next=)나 냉장고.
 * 실패·취소: 로그인 화면으로 돌아가 오류 토스트(OAUTH_FAILED 등)를 띄운다.
 * 네이버 재인증으로 계정 삭제를 시작한 것이면(#98) 로그인 대신 삭제(API 10)하고 로그인 화면으로, 실패·취소면 설정으로 돌아간다.
 */
export function OAuthCallbackContainer({
  provider = null,
  callback,
  live = false,
}: OAuthCallbackContainerProps) {
  const router = useRouter();
  const queryClient = useQueryClient();
  const code = callback?.code ?? null;
  const state = callback?.state ?? null;
  const error = callback?.error ?? null;

  useEffect(() => {
    if (!live) return;
    if (provider === null) {
      showFlashToast(getErrorMessageByCode("OAUTH_PROVIDER_UNSUPPORTED"), "error", LOGIN_PATH);
      router.replace(LOGIN_PATH);
      return;
    }
    let cancelled = false;
    void completeSocialLogin(provider, { code, state, error }).then((result) => {
      if (cancelled) return;
      if (result.ok) {
        // 앞서 다른 계정으로 받아 둔 값이 보이지 않게 비우고 간다
        queryClient.clear();
        // 계정을 지웠으면 로그인 화면에 성공 토스트를 띄운다(#98)
        if (result.accountDeleted) showFlashToast(ACCOUNT_DELETED_MESSAGE, "success", LOGIN_PATH);
        router.replace(result.path);
        return;
      }
      // 네이버 재인증으로 계정을 지우다 실패·취소하면 설정으로 돌아간다(#98). 취소는 알림 없이
      const destination = result.returnTo ?? LOGIN_PATH;
      if (result.message) showFlashToast(result.message, "error", destination);
      router.replace(result.returnTo ?? loginUrl(result.next));
    });
    return () => {
      cancelled = true;
    };
  }, [live, provider, code, state, error, router, queryClient]);

  return (
    <main className={styles.main} aria-busy="true">
      <Spinner size={48} label="로그인하는 중" />
    </main>
  );
}
