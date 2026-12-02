import type { Metadata } from "next";

import { RatingContainer } from "../_components/RatingContainer/RatingContainer";

export const metadata: Metadata = {
  title: "내가 준 평가",
  robots: { index: false },
};

/** 내가 보낸 평가 보기(/test/rating/view). 읽기만 한다. */
export default function TestRatingViewPage() {
  return <RatingContainer mode="view" />;
}
