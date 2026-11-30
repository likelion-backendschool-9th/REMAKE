import type { ReactNode } from "react";

import { TestTaskReturnButton } from "./_components/TestTaskReturnButton/TestTaskReturnButton";

/**
 * /user 화면 공통. 지금은 1·2차 테스트 중에만 보이는 "과제 목록" 버튼만 얹는다(테스트가 끝나면 이 파일을 지운다).
 */
export default function UserLayout({ children }: { children: ReactNode }) {
  return (
    <>
      {children}
      <TestTaskReturnButton />
    </>
  );
}
