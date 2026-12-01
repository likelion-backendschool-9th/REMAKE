import type { Metadata } from "next";

import { RatingContainer } from "./_components/RatingContainer/RatingContainer";

export const metadata: Metadata = {
  title: "테스트 평가",
  robots: { index: false },
};

/** 1·2차 테스트 별점 페이지(/test/rating). 테스트 인덱스의 "테스트 완료"로 들어온다. 테스트가 끝나면 /test와 함께 지운다. */
export default function TestRatingPage() {
  return <RatingContainer mode="edit" />;
}
