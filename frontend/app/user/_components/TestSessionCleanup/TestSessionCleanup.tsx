"use client";

import { useEffect, useSyncExternalStore } from "react";

import { useProfileQuery } from "@/lib/queries/profile";
import { clearTestSession, hasTestSession, subscribeTestSession } from "@/lib/test-session";

/**
 * 테스트 표시가 남은 브라우저를 일반 계정으로 쓰고 있으면 표시를 지운다(#577).
 * 소셜 로그인 성공 때도 지우지만(social-auth), 로그인 상태가 계속 이어진 브라우저(1차 테스터·팀원)는 새로 로그인하지 않아
 * 표시가 남는다. 남으면 로그인이 풀릴 때 /test로 간다. 표시가 있을 때만 프로필을 불러, 일반 사용자에게는 요청이 늘지 않는다.
 * 테스트가 끝나면 /test와 함께 지운다.
 */
export function TestSessionCleanup() {
  const marked = useSyncExternalStore(subscribeTestSession, hasTestSession, () => false);
  const { data: profile } = useProfileQuery({ enabled: marked });

  useEffect(() => {
    if (marked && profile && profile.provider !== "TEST") clearTestSession();
  }, [marked, profile]);

  return null;
}
