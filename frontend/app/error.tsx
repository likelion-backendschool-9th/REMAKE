"use client";

import { Button } from "@/components/Button/Button";
import { ResultState } from "@/components/ResultState/ResultState";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { isTimeoutError } from "@/lib/api/errors";

import { TimeoutContainer } from "./_components/TimeoutContainer/TimeoutContainer";

import styles from "./error.module.css";

/**
 * 화면을 그리다 난 오류를 받는 앱 전체 경계(blueprint §12).
 * 처음 불러오기 시간 초과(lib/query-client.ts throwOnError)는 타임아웃 화면, 그 밖(예상하지 못한 오류)은 결과 안내와 다시 시도.
 * 다른 화면으로 이동하면 Next가 경계를 풀어 그 화면을 다시 그린다
 */
export default function Error({ error, retry }: { error: unknown; retry: () => void }) {
  if (isTimeoutError(error)) return <TimeoutContainer />;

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
