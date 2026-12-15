"use client";

import { useEffect } from "react";

import { useQueryErrorResetBoundary } from "@tanstack/react-query";

import { isTimeoutError } from "@/api/errors";
import { Button } from "@/components/Button/Button";
import { ResultState } from "@/components/ResultState/ResultState";
import { SubHeader } from "@/components/SubHeader/SubHeader";

import { TimeoutContainer } from "./_components/TimeoutContainer/TimeoutContainer";

import styles from "./error.module.css";

/**
 * 화면을 그리다 난 오류를 받는 앱 전체 경계(blueprint §12).
 * 처음 불러오기 시간 초과(app/_lib/query-client.ts throwOnError)는 타임아웃 화면, 그 밖(예상하지 못한 오류)은 결과 안내와 다시 시도.
 * 다른 화면으로 이동하면 Next가 경계를 풀어 그 화면을 다시 그린다
 */
export default function Error({ error, retry }: { error: unknown; retry: () => void }) {
  const { reset } = useQueryErrorResetBoundary();
  const isTimeout = isTimeoutError(error);

  // TanStack Query는 throwOnError로 던진 조회를 경계를 초기화하기 전까지 다시 마운트돼도 부르지 않고(retryOnMount=false) 다시 던진다.
  // 타임아웃 화면이 뜨면 바로 초기화해, ←·"이전 페이지로 이동"·브라우저 뒤로 가기 뒤 같은 조회를 쓰는 화면(예: /user 레이아웃의
  // 알림 요약)에 다시 들어올 때 요청을 다시 보내게 한다. 또 시간 초과면 그때 다시 이 화면이 뜬다
  useEffect(() => {
    if (isTimeout) reset();
  }, [isTimeout, reset]);

  if (isTimeout) return <TimeoutContainer />;

  return (
    <>
      <SubHeader />
      <main className={styles.main}>
        <ResultState
          variant="error"
          title="문제가 생겼어요"
          description="잠시 후 다시 시도해 주세요."
          action={<Button onClick={retry}>다시 시도하기</Button>}
        />
      </main>
    </>
  );
}
