import type { Metadata } from "next";

import { RatingDoneContainer } from "../../_components/RatingDoneContainer/RatingDoneContainer";

export const metadata: Metadata = {
  title: "테스트 완료",
  robots: { index: false },
};

/** 평가를 보낸 직후 안내(/test/rating/done). "내가 준 평가 보기"로 보낸 평가를 확인한다. */
export default function TestRatingDonePage() {
  return <RatingDoneContainer kind="sent" />;
}
