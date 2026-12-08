import type { Metadata } from "next";

import { RatingDoneContainer } from "../../_components/RatingDoneContainer/RatingDoneContainer";

export const metadata: Metadata = {
  title: "테스트 완료",
  robots: { index: false },
};

/**
 * 이번 회차 평가를 이미 마친 계정이 별점 페이지를 다시 열었을 때 안내(/test/rating/finished, 피그마 Frame 7539, #472).
 * 1차는 "2차 테스트가 열리면 다시 테스트해 주세요", 2차는 감사 문구를 보여 준다.
 */
export default function TestRatingFinishedPage() {
  return <RatingDoneContainer kind="finished" />;
}
