"use client";

import { useSyncExternalStore } from "react";
import Link from "next/link";

import { TRANSITION_FORWARD } from "@/lib/nav-transition";
import { getTestSession, subscribeTestSession, TEST_PATH } from "@/lib/test-session";

import styles from "./TestTaskReturnButton.module.css";

/**
 * 1·2차 테스트 중(이 기기에서 /test로 테스트 계정 로그인을 했을 때)에만 /user 화면 왼쪽 아래에 뜨는 "과제 리스트" 버튼.
 * 과제를 하다가 /test로 돌아오는 길이다. 테스트가 아니면(일반 사용자) 그리지 않는다. 모양은 피그마 테스트 페이지를 따른다.
 */
export function TestTaskReturnButton() {
  const session = useSyncExternalStore(subscribeTestSession, getTestSession, () => null);
  if (!session) return null;

  return (
    // 화면에 보이자마자 /test를 미리 받지 않는다. 미리 받기가 화면 첫 로딩과 대역폭을 다퉈 LCP를 늦췄다(#537).
    // 누른 뒤에 받는다(App Router의 prefetch={false}는 마우스를 올려도 미리 받지 않는다)
    <Link
      href={TEST_PATH}
      prefetch={false}
      className={styles.button}
      transitionTypes={[...TRANSITION_FORWARD]}
    >
      과제 리스트
    </Link>
  );
}
