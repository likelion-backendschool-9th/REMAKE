"use client";

import { useSyncExternalStore } from "react";
import Link from "next/link";

import { ClipboardListIcon } from "@solar-icons/react/linear";

import { getTestSession, subscribeTestSession, TEST_PATH } from "@/lib/test-session";

import styles from "./TestTaskReturnButton.module.css";

/**
 * 1·2차 테스트 중(이 기기에서 /test로 테스트 계정 로그인을 했을 때)에만 /user 화면 왼쪽 아래에 뜨는 "과제 목록" 버튼.
 * 과제를 하다가 /test로 돌아오는 길이다. 테스트가 아니면(일반 사용자) 그리지 않는다. 피그마에 없는 임시 버튼.
 */
export function TestTaskReturnButton() {
  const session = useSyncExternalStore(subscribeTestSession, getTestSession, () => null);
  if (!session) return null;

  return (
    <Link href={TEST_PATH} className={styles.button}>
      <ClipboardListIcon className={styles.icon} aria-hidden="true" />
      과제 목록
    </Link>
  );
}
