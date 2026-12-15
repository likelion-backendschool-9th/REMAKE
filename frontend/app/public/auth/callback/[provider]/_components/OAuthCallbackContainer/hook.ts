import { useEffect, useSyncExternalStore } from "react";
import { useRouter } from "next/navigation";

import { useQueryClient } from "@tanstack/react-query";

import { ACCOUNT_DELETED_MESSAGE } from "@/lib/auth/account-deletion";
import { HOME_PATH, LOGIN_PATH, loginUrl } from "@/lib/auth/login-redirect";
import type { SocialProvider } from "@/lib/auth/oauth";
import { requestCoachMark } from "@/lib/coach-mark";
import { getErrorMessageByCode } from "@/lib/error-messages";
import { showFlashToast } from "@/lib/flash-toast";

import {
  completeSocialLogin,
  expectsHomeAfterLogin,
  type SocialCallbackParams,
} from "../../../../_lib/social-auth";

export type OAuthCallbackOptions = {
  /** 주소의 제공자. kakao·naver·google이 아니면 null */
  provider?: SocialProvider | null;
  /** 인증 화면이 돌려준 code·state·error */
  callback?: SocialCallbackParams;
  /** true면 로그인 API를 부르고 이동한다. 값을 읽는 동안(Suspense)은 false로 가운데 로딩만 보인다 */
  live?: boolean;
  /** 처음부터 냉장고 스켈레톤으로 기다린다. 미리보기용(실제 화면은 기기 기록으로 정한다) */
  initialOpensHome?: boolean;
};

const subscribeNothing = () => () => {};

/**
 * 돌아온 code로 로그인(API 1)하고 다음 화면으로 바꿔 간다(replace). 실패·취소는 로그인 화면(또는 설정)으로 토스트와 함께 돌아간다.
 * 돌려주는 값은 기다리는 동안 냉장고 스켈레톤을 보일지(opensHome)다.
 */
export function useOAuthCallback({
  provider = null,
  callback,
  live = false,
  initialOpensHome = false,
}: OAuthCallbackOptions) {
  const router = useRouter();
  const queryClient = useQueryClient();
  const code = callback?.code ?? null;
  const state = callback?.state ?? null;
  const error = callback?.error ?? null;
  // 서버 렌더링에서는 기기 기록을 읽지 못해 스피너로 그리고, 브라우저에서 정한다(구독할 바뀜은 없다)
  const opensHome = useSyncExternalStore(
    subscribeNothing,
    () =>
      initialOpensHome ||
      (live && provider !== null && expectsHomeAfterLogin(provider, { code, state, error })),
    () => initialOpensHome,
  );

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
        // 로그인하고 냉장고로 처음 들어가면 사용 가이드를 한 번 띄운다. 온보딩 전 계정은 온보딩 완료에서,
        // 원래 보던 화면(?next=)으로 돌아가는 재로그인은 띄우지 않는다
        if (result.path === HOME_PATH) requestCoachMark();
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

  return { opensHome };
}
