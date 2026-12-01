"use client";

import { useRouter } from "next/navigation";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { ResultState } from "@/components/ResultState/ResultState";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { TEST_PATH } from "@/lib/test-session";

import styles from "./RatingDoneContainer.module.css";

/**
 * 평가를 보낸 직후 안내(피그마 테스트 페이지 "테스트가 완료 됐습니다").
 * 평가를 마친 같은 계정이 다시 로그인했을 때 보이는 "1차 테스트를 완료 하셨습니다"(Frame 7539)는 별도 작업이다.
 */
export function RatingDoneContainer() {
  const router = useRouter();
  return (
    <div className={styles.page}>
      <SubHeader title="과제 리스트로 돌아가기" onBack={() => router.push(TEST_PATH)} />
      <div className={styles.body}>
        <ResultState
          variant="info"
          title="테스트가 완료 됐습니다"
          description="테스트에 응해주셔서 감사합니다!"
        />
      </div>
      <BottomBar>
        <Button onClick={() => router.push("/test/rating/view")}>내가 준 평가 보기</Button>
      </BottomBar>
    </div>
  );
}
