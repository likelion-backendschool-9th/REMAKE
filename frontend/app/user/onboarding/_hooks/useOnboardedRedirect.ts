"use client";

import { useEffect } from "react";
import { useRouter } from "next/navigation";

import { HOME_PATH } from "@/lib/auth/login-redirect";
import { replaceTab } from "@/lib/nav-transition";
import { useProfileQuery } from "@/lib/queries/profile";

/**
 * 이미 온보딩을 마친 회원이 온보딩 주소로 들어오면 냉장고로 바로 보낸다(#443, 온보딩은 첫 로그인에만).
 * 완료 여부는 서버 프로필(API 5)의 onboardingCompleted로만 판단하고 브라우저 저장소에 기억하지 않는다.
 * ready: 입력 화면을 그려도 되는지. 프로필을 받기 전이나 이동하는 중에는 false라 이미 마친 회원에게 입력 화면이 잠깐도 보이지 않는다.
 * 프로필을 받지 못하면(네트워크 오류 등) 온보딩을 막지 않는다. 저장할 때 서버가 다시 확인한다(재호출은 400).
 * recheck: 저장이 실패했을 때 다시 확인한다. 다른 탭·기기에서 먼저 마쳤으면 냉장고로 보낸다.
 */
export function useOnboardedRedirect(enabled: boolean) {
  const router = useRouter();
  const profile = useProfileQuery({ enabled });
  const completed = profile.data?.onboardingCompleted === true;

  useEffect(() => {
    if (enabled && completed) replaceTab(router, HOME_PATH);
  }, [enabled, completed, router]);

  return {
    ready: !enabled || ((profile.isSuccess || profile.isError) && !completed),
    recheck: () => {
      if (enabled) void profile.refetch();
    },
  };
}
