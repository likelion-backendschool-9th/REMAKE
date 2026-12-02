"use client";

import { useEffect } from "react";
import { useRouter } from "next/navigation";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { ResultState } from "@/components/ResultState/ResultState";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { TextButton } from "@/components/TextButton/TextButton";
import { useSatisfactionScoresQuery } from "@/lib/queries/satisfaction-scores";
import { TEST_PATH, TEST_RATING_PATH } from "@/lib/test-session";

import { hasSentRating } from "../../_lib/rating";

import styles from "./RatingDoneContainer.module.css";

type RatingDoneContainerProps = {
  /**
   * sent = 평가를 보낸 직후(피그마 "테스트가 완료 됐습니다").
   * finished = 이번 회차 평가를 이미 마친 계정이 다시 별점 페이지를 열었을 때(Frame 7539, #472). 회차에 따라 문구가 바뀐다.
   */
  kind: "sent" | "finished";
  /**
   * 테스트 과제 목록(/test)에 과제 목록 대신 띄울 때 넘긴다(#494). 이때는 이 화면이 과제 목록 자리라 "과제 리스트로 돌아가기"를 두지 않고,
   * 같은 기기로 다음 테스터가 이어서 할 수 있게 "다른 계정으로 로그인"을 둔다.
   */
  onSwitchAccount?: () => void;
};

const FINISHED_TEXT: Record<number, { title: string; description: string }> = {
  1: {
    title: "1차 테스트를 완료 하셨습니다",
    description: "2차 테스트 오픈에 다시 테스트 해주세요",
  },
  2: { title: "2차 테스트를 완료 하셨습니다", description: "테스트에 응해주셔서 감사합니다" },
};

/** 평가를 마친 뒤 안내. 아래 "내가 준 평가 보기"로 보낸 평가를 읽기 화면에서 확인한다. */
export function RatingDoneContainer({ kind, onSwitchAccount }: RatingDoneContainerProps) {
  const onTestHome = onSwitchAccount !== undefined;
  const router = useRouter();
  // 회차는 서버가 날짜로 정하므로 저장한 점수 조회의 round를 쓴다. 보낸 직후 화면은 조회하지 않는다
  const saved = useSatisfactionScoresQuery({ enabled: kind === "finished" });
  const sent = hasSentRating(saved.data);

  // 평가를 마치지 않았는데 주소로 열었으면 별점 입력 화면으로 보낸다(과제 목록에 띄울 때는 과제 목록이 정한다)
  useEffect(() => {
    if (kind === "finished" && !onTestHome && saved.isSuccess && !sent) {
      router.replace(TEST_RATING_PATH);
    }
  }, [kind, onTestHome, saved.isSuccess, sent, router]);

  let content;
  if (kind === "sent") {
    content = (
      <ResultState
        variant="info"
        title="테스트가 완료 됐습니다"
        description="테스트에 응해주셔서 감사합니다!"
      />
    );
  } else if (saved.isError) {
    content = (
      <ResultState
        variant="error"
        title="평가를 불러오지 못했어요"
        description="잠시 뒤 다시 열어 주세요"
      />
    );
  } else if (saved.data && sent) {
    const text = FINISHED_TEXT[saved.data.round] ?? FINISHED_TEXT[1];
    content = <ResultState variant="info" title={text.title} description={text.description} />;
  } else {
    content = <ResultState variant="loading" title="확인하고 있어요" />;
  }

  return (
    <div className={styles.page}>
      {!onTestHome && (
        <SubHeader title="과제 리스트로 돌아가기" onBack={() => router.push(TEST_PATH)} />
      )}
      <div className={styles.body}>
        {content}
        {onSwitchAccount && (
          <TextButton tone="neutral" onClick={onSwitchAccount}>
            다른 계정으로 로그인
          </TextButton>
        )}
      </div>
      {/* 이미 마친 계정 안내는 평가를 불러온 뒤에만 켠다. 불러오지 못했으면 볼 평가가 없으니 숨긴다 */}
      {!(kind === "finished" && saved.isError) && (
        <BottomBar>
          <Button
            disabled={kind === "finished" && !(saved.data && sent)}
            onClick={() => router.push(`${TEST_RATING_PATH}/view`)}
          >
            내가 준 평가 보기
          </Button>
        </BottomBar>
      )}
    </div>
  );
}
