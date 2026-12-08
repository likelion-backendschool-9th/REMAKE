import type { Metadata } from "next";

import { AboutTeamContainer } from "./_components/AboutTeamContainer/AboutTeamContainer";

export const metadata: Metadata = {
  title: "About us",
  description: "AI 냉장고 비서 리메이크 프로젝트와 만든 팀을 소개합니다.",
};

/** About us 공개 페이지(피그마 디자인 > About us 6602:7254). 로그인 없이 연다 */
export default function AboutTeamPage() {
  return <AboutTeamContainer />;
}
