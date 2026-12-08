"use client";

import { useEffect, useState, useSyncExternalStore } from "react";
import { useRouter } from "next/navigation";

import { useQuery, useQueryClient } from "@tanstack/react-query";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { Checkbox } from "@/components/Checkbox/Checkbox";
import { ConfirmModal } from "@/components/ConfirmModal/ConfirmModal";
import { TextButton } from "@/components/TextButton/TextButton";
import { api, unwrap } from "@/lib/api/client";
import { HOME_PATH } from "@/lib/auth/login-redirect";
import { dismissCoachMark, requestCoachMark } from "@/lib/coach-mark";
import { dayjs, todayInKst } from "@/lib/dayjs";
import { flushEvents, setEventsAuthenticated } from "@/lib/events";
import { stopMealPlanWatch } from "@/lib/meal-plan-generation-watch";
import { useSatisfactionScoresQuery } from "@/lib/queries/satisfaction-scores";
import {
  bugSeverityLabel,
  formatBugReportAddress,
  getTestBugReports,
  subscribeTestBugReports,
  type TestBugReport,
} from "@/lib/test-bug-reports";
import {
  getTestSession,
  markTestEntered,
  refreshTestSessionDate,
  startTestSession,
  subscribeTestSession,
  TEST_RATING_PATH,
  TEST_TASKS,
  toggleTestTaskDone,
} from "@/lib/test-session";

import { hasSentRating } from "../../_lib/rating";
import { RatingDoneContainer } from "../RatingDoneContainer/RatingDoneContainer";
import { TestAccountLoginForm } from "../TestAccountLoginForm/TestAccountLoginForm";

import styles from "./TestHomeContainer.module.css";

const PROFILE_KEY = ["test", "profile"] as const;
const NO_BUG_REPORTS: TestBugReport[] = [];

/**
 * 1·2차 테스트 진입(/test, 피그마에 없는 임시 화면). 테스트 계정으로 로그인하면 과제 3개를 순서대로 보여 준다.
 * 아래 큰 버튼 하나("테스트 시작")로 과제를 차례로 진행하고(AI 레시피 → 영수증 → 식단표), 화면 왼쪽 아래 "과제 리스트" 버튼(TestTaskReturnButton)으로 돌아온다.
 * 3개를 모두 마치면 버튼이 "테스트 완료"로 바뀌고 별점 페이지(/test/rating)로 간다(피그마 테스트 페이지 Frame 7535·7536).
 * 이번 회차 평가까지 보낸 계정은 과제 목록 대신 평가를 마친 안내(Frame 7539)를 보여 준다(#494).
 * 체크 표시는 테스터 안내용이고, 성공·실패 수치는 서버 이벤트로 센다.
 */
export function TestHomeContainer() {
  const router = useRouter();
  const queryClient = useQueryClient();
  useEffect(() => {
    markTestEntered();
    refreshTestSessionDate();
  }, []);
  const session = useSyncExternalStore(subscribeTestSession, getTestSession, () => null);
  const bugReports = useSyncExternalStore(
    subscribeTestBugReports,
    getTestBugReports,
    () => NO_BUG_REPORTS,
  );
  // 테스트 계정(provider TEST)으로 로그인돼 있는지 본다. 401이면 로그인 입력란을 보인다
  const profile = useQuery({
    queryKey: PROFILE_KEY,
    queryFn: async () => unwrap(await api.GET("/api/v1/user/profile")),
    retry: false,
  });
  // 이 기기에 남은 신고 사본 중 지금 계정이 오늘(과제 체크와 같은 날짜 기준) 남긴 것만 보인다.
  // 1차 때나 같은 기기를 쓴 다른 테스터의 신고는 숨기기만 하고 지우지 않는다(서버 저장에 실패한 신고를 옮겨 적을 수 있게)
  const sessionBugReports = session
    ? bugReports.filter(
        (report) =>
          report.loginId === session.loginId &&
          todayInKst(new Date(report.createdAt)) === session.startedOn,
      )
    : NO_BUG_REPORTS;
  const loggedIn = profile.isSuccess && profile.data.provider === "TEST" && session !== null;
  // 이번 회차 평가를 이미 보냈는지. 불러오지 못하면 과제 목록을 그대로 보여 준다
  const rating = useSatisfactionScoresQuery({ enabled: loggedIn });
  const ratingSent = hasSentRating(rating.data);

  /**
   * 계정이 바뀌었을 때(로그인·로그아웃). 이전 계정의 조회 결과는 지우고, 이 화면의 프로필 조회는 처음 상태로 되돌려 다시 부른다.
   * clear()로 통째로 비우면 이 화면이 보고 있는 프로필 조회도 사라져 다시 불리지 않으므로, 프로필만 resetQueries로 다시 부른다.
   */
  const refreshAccount = () => {
    queryClient.removeQueries({ predicate: (query) => query.queryKey[0] !== PROFILE_KEY[0] });
    void queryClient.resetQueries({ queryKey: PROFILE_KEY });
  };

  const handleLoggedIn = (loginId: string) => {
    startTestSession(loginId);
    // 테스트 계정은 서버가 온보딩을 대신 마쳐 "완료" 화면을 지나지 않는다. 그래서 로그인할 때 사용 가이드 신호를 켠다.
    // "테스트 시작"으로 냉장고에 도착하면 일반 사용자처럼 한 번 뜬다(lib/coach-mark)
    requestCoachMark();
    refreshAccount();
  };

  const handleSwitchAccount = async () => {
    // 로그아웃 전에 쌓인 이벤트를 보낸다(blueprint §11). 실패해도 계정 바꾸기는 진행한다
    await flushEvents("logout").catch(() => undefined);
    await api.POST("/api/v1/user/auth/logout").catch(() => undefined);
    // lib/auth/logout.ts를 타지 않으므로 식단표 감시도 여기서 지운다(공용 QA에서 A→B 전환 시 A 결과 토스트 방지)
    stopMealPlanWatch();
    // 이전 계정이 냉장고에 가지 않아 남은 사용 가이드 신호도 지운다. 다음 계정은 로그인할 때 다시 켠다
    dismissCoachMark();
    // 로그인 확인 표시를 지운다. 남으면 로그인 화면 새로고침에서 로그인 전 이벤트를 먼저 빼 버린다
    setEventsAuthenticated(false);
    refreshAccount();
  };

  const doneCount = session
    ? TEST_TASKS.filter((task) => session.done.includes(task.id)).length
    : 0;
  const allDone = doneCount === TEST_TASKS.length;
  // "테스트 시작"은 남은 과제가 있으면 앱의 첫 화면(냉장고)으로 간다. 로그인한 사용자가 처음 보는 화면과 같게 두고,
  // 과제 화면까지 가는 길은 테스터가 직접 찾게 한다(질문 recipe_start 등이 그 길을 잰다). 3개를 모두 마치면 "테스트 완료"로 별점 페이지에 간다
  const hasNextTask = session ? TEST_TASKS.some((task) => !session.done.includes(task.id)) : false;
  // 직접 체크만 되고 자동 확인은 안 된 과제. 잘못 체크하고 평가로 넘어가는 일을 막으려고 "테스트 완료" 때 한 번 묻는다
  const manualOnlyTasks = session
    ? TEST_TASKS.filter((task) => session.done.includes(task.id) && !session.auto.includes(task.id))
    : [];
  const [confirmingFinish, setConfirmingFinish] = useState(false);
  const handleStart = () => {
    if (hasNextTask) {
      router.push(HOME_PATH);
      return;
    }
    if (manualOnlyTasks.length > 0) {
      setConfirmingFinish(true);
      return;
    }
    router.push(TEST_RATING_PATH);
  };
  const handleConfirmFinish = () => {
    setConfirmingFinish(false);
    router.push(TEST_RATING_PATH);
  };

  if (loggedIn && ratingSent) {
    return <RatingDoneContainer kind="finished" onSwitchAccount={handleSwitchAccount} />;
  }

  return (
    <main className={styles.main}>
      <header className={styles.header}>
        <p className={styles.eyebrow}>리메이크 사용성 테스트</p>
        <h1 className={styles.title}>
          {loggedIn ? "과제 3개를 순서대로 해 주세요" : "테스트 계정으로 로그인해 주세요"}
        </h1>
        <p className={styles.lead}>
          {loggedIn
            ? "막히면 화면 왼쪽 아래 '버그 신고'를 눌러 주세요. 과제를 마치면 그 아래 '과제 리스트'로 돌아와요. 끝낸 과제는 자동으로 체크되고, 체크되지 않았다면 직접 체크해 주세요."
            : "안내받은 아이디와 비밀번호를 넣어 주세요."}
        </p>
      </header>

      {profile.isPending || (loggedIn && rating.isPending) ? (
        <p className={styles.status} role="status">
          확인하고 있어요
        </p>
      ) : loggedIn ? (
        <section className={styles.tasks} aria-labelledby="test-tasks-title">
          <div className={styles.tasksHeader}>
            <h2 id="test-tasks-title" className={styles.account}>
              {session.loginId}
            </h2>
            <p className={styles.progress}>
              {doneCount}/{TEST_TASKS.length} 완료
            </p>
          </div>

          <ol className={styles.list}>
            {TEST_TASKS.map((task, index) => {
              const done = session.done.includes(task.id);
              const auto = session.auto.includes(task.id);
              return (
                <li key={task.id} className={styles.card} data-done={done || undefined}>
                  {/* 20px 체크박스는 휴대폰에서 누르기 어려워 둘레를 44×44로 넓힌다. 카드 나머지는 눌러도 체크되지 않는다 */}
                  <label className={styles.checkArea}>
                    <Checkbox
                      checked={done}
                      onChange={() => toggleTestTaskDone(task.id)}
                      disabled={auto}
                      aria-label={`${task.title} 완료`}
                    />
                  </label>
                  {/* 카드를 눌러 과제를 시작하려다 체크되는 일이 있어, 체크는 체크박스를 눌렀을 때만 바뀐다(label로 묶지 않음) */}
                  <div className={styles.body}>
                    <span className={styles.taskTitle}>
                      {index + 1}. {task.title}
                    </span>
                    <span className={styles.taskDescription}>{task.description}</span>
                    {done && (
                      <span className={styles.taskStatus} data-auto={auto || undefined}>
                        {auto ? "자동으로 확인됐어요" : "직접 체크했어요"}
                      </span>
                    )}
                  </div>
                </li>
              );
            })}
          </ol>

          <TextButton tone="neutral" className={styles.switch} onClick={handleSwitchAccount}>
            다른 계정으로 로그인
          </TextButton>

          {sessionBugReports.length > 0 && (
            <section className={styles.reports} aria-labelledby="test-bug-reports-title">
              <h2 id="test-bug-reports-title" className={styles.reportsTitle}>
                버그 신고
              </h2>
              <ul className={styles.reportList}>
                {sessionBugReports.map((report) => (
                  <li key={report.id} className={styles.report}>
                    <p className={styles.reportMessage}>{report.message}</p>
                    <p className={styles.reportMeta}>
                      <span className={styles.reportPath}>
                        {formatBugReportAddress(report.path)}
                      </span>
                      <span className={styles.reportSeverity}>
                        {bugSeverityLabel(report.severity)}
                      </span>
                    </p>
                    <p className={styles.reportSub}>
                      {report.loginId} ·{" "}
                      <time dateTime={report.createdAt}>
                        {dayjs(report.createdAt).format("M/D HH:mm")}
                      </time>
                      {!report.sent && <span className={styles.reportUnsent}>서버 저장 안 됨</span>}
                    </p>
                  </li>
                ))}
              </ul>
            </section>
          )}

          <BottomBar>
            <Button onClick={handleStart}>{allDone ? "테스트 완료" : "테스트 시작"}</Button>
          </BottomBar>

          <ConfirmModal
            isOpen={confirmingFinish}
            onClose={() => setConfirmingFinish(false)}
            onConfirm={handleConfirmFinish}
            title="과제를 모두 마치셨나요?"
            message={`자동으로 확인되지 않은 과제가 있어요: ${manualOnlyTasks.map((task) => task.title).join(", ")}. 아직 하지 않았다면 체크를 풀고 과제를 먼저 해 주세요. 평가는 보낸 뒤에 고칠 수 없어요.`}
            confirmLabel="평가하러 가기"
            cancelLabel="돌아가기"
          />
        </section>
      ) : (
        <TestAccountLoginForm onLoggedIn={handleLoggedIn} />
      )}
    </main>
  );
}
