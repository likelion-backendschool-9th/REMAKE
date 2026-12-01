import type { Metadata } from "next";

import { TestHomeContainer } from "./_components/TestHomeContainer/TestHomeContainer";

export const metadata: Metadata = {
  title: "사용성 테스트",
  robots: { index: false },
};

/**
 * 1·2차 테스트 진입(/test). WBS 화면 목록·라우트 규칙(/{역할}/{기능}/{자원}) 밖의 임시 화면이다(2026-11-29 사용자 결정).
 * 테스트가 끝나면 이 폴더, app/user/_components/TestFloatingTools(버그 신고·과제 리스트 버튼), lib/test-session.ts, 서버의 테스트 계정 로그인을 함께 지운다.
 */
export default function TestPage() {
  return <TestHomeContainer />;
}
