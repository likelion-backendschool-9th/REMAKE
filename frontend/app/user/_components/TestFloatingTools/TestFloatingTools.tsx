import { BugReportButton } from "./BugReportButton/BugReportButton";
import { TestTaskReturnButton } from "./TestTaskReturnButton/TestTaskReturnButton";

import styles from "./TestFloatingTools.module.css";

/**
 * 1·2차 테스트 중 /user 화면 왼쪽 아래에 쌓이는 버튼(피그마 테스트 페이지): 위 "버그 신고", 아래 "과제 리스트".
 * 각 버튼이 테스트 중인지 스스로 판단해 그리지 않을 수 있다. 테스트가 끝나면 이 폴더를 통째로 지운다(#379).
 */
export function TestFloatingTools() {
  return (
    <div className={styles.tools}>
      <BugReportButton />
      <TestTaskReturnButton />
    </div>
  );
}
