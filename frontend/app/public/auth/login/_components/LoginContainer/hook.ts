import { useEffect, useSyncExternalStore } from "react";

import { useTimedToast } from "@/hooks/useTimedToast";
import {
  LOGIN_PATH,
  readNextPath,
  readSuspendedNotice,
  SUSPENDED_PARAM,
} from "@/lib/auth/login-redirect";
import type { SocialProvider } from "@/lib/auth/oauth";
import { getRecentProvider, subscribeRecentProvider } from "@/lib/auth/recent-provider";
import { getErrorMessageByCode } from "@/lib/error-messages";
import { track } from "@/lib/events";
import { subscribeFlashToast, takeFlashToast } from "@/lib/flash-toast";

import { startSocialLogin } from "../../../_lib/social-auth";

type LoginToast = {
  message: string;
  variant: "default" | "success" | "error";
};

export type LoginContainerOptions = {
  /** 최근 로그인 제공자. 기본(undefined)은 기기에 저장된 값을 읽는다. 미리보기에서 상태를 정할 때 넘긴다 */
  recentProvider?: SocialProvider | null;
};

/** 최근 로그인 제공자, 돌아오는 화면·정지 안내 토스트, 소셜 로그인 시작 */
export function useLoginContainer({ recentProvider }: LoginContainerOptions) {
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

  return { recent, toast, handleLogin };
}
