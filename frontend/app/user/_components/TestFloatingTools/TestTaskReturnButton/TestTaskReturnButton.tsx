"use client";

import { useSyncExternalStore } from "react";
import Link from "next/link";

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
    <Link href={TEST_PATH} className={styles.button}>
      과제 리스트
    </Link>
  );
}
