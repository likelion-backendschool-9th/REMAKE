"use client";

import { useEffect, useSyncExternalStore } from "react";
import Link from "next/link";

import { CheckCircleIcon } from "@solar-icons/react/bold";
import { useQuery, useQueryClient } from "@tanstack/react-query";

import { Checkbox } from "@/components/Checkbox/Checkbox";
import { TextButton } from "@/components/TextButton/TextButton";
import { api, unwrap } from "@/lib/api/client";
import { dayjs } from "@/lib/dayjs";
import { flushEvents, setEventsAuthenticated } from "@/lib/events";
import {
  bugSeverityLabel,
  getTestBugReports,
  subscribeTestBugReports,
  type TestBugReport,
} from "@/lib/test-bug-reports";
import {
  getTestSession,
  markTestEntered,
  startTestSession,
  subscribeTestSession,
  TEST_TASKS,
  toggleTestTaskDone,
} from "@/lib/test-session";

import { TestAccountLoginForm } from "../TestAccountLoginForm/TestAccountLoginForm";

import styles from "./TestHomeContainer.module.css";

const PROFILE_KEY = ["test", "profile"] as const;
const NO_BUG_REPORTS: TestBugReport[] = [];

/**
 * 1·2차 테스트 진입(/test, 피그마에 없는 임시 화면). 테스트 계정으로 로그인하면 과제 3개를 순서대로 보여 준다.
 * 과제를 누르면 실제 화면으로 가고, 화면 아래 "과제 목록" 버튼(TestTaskReturnButton)으로 돌아온다.
 * "완료했어요" 표시는 테스터 안내용이고, 성공·실패 수치는 서버 이벤트로 센다.
 */
export function TestHomeContainer() {
  const queryClient = useQueryClient();
  useEffect(() => {
    markTestEntered();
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
  const loggedIn = profile.isSuccess && profile.data.provider === "TEST" && session !== null;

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
    refreshAccount();
  };

  const handleSwitchAccount = async () => {
    // 로그아웃 전에 쌓인 이벤트를 보낸다(blueprint §11). 실패해도 계정 바꾸기는 진행한다
    await flushEvents("logout").catch(() => undefined);
    await api.POST("/api/v1/user/auth/logout").catch(() => undefined);
    // 로그인 확인 표시를 지운다. 남으면 로그인 화면 새로고침에서 로그인 전 이벤트를 먼저 빼 버린다
    setEventsAuthenticated(false);
    refreshAccount();
  };

  const doneCount = session
    ? TEST_TASKS.filter((task) => session.done.includes(task.id)).length
    : 0;

  return (
    <main className={styles.main}>
      <header className={styles.header}>
        <p className={styles.eyebrow}>리메이크 사용성 테스트</p>
        <h1 className={styles.title}>
          {loggedIn ? "과제 3개를 순서대로 해 주세요" : "테스트 계정으로 로그인해 주세요"}
        </h1>
        <p className={styles.lead}>
          {loggedIn
            ? "막히면 화면 오른쪽 아래 '버그 신고'를 눌러 주세요. 과제를 마치면 화면 왼쪽 아래 '과제 목록'으로 돌아와요."
            : "안내받은 아이디와 비밀번호를 넣어 주세요."}
        </p>
      </header>

      {profile.isPending ? (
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
              const checkboxId = `test-task-${task.id}`;
              return (
                <li key={task.id} className={styles.card} data-done={done || undefined}>
                  <span className={styles.number} aria-hidden="true">
                    {done ? <CheckCircleIcon /> : index + 1}
                  </span>
                  <div className={styles.body}>
                    <h3 className={styles.taskTitle}>{task.title}</h3>
                    <p className={styles.taskDescription}>{task.description}</p>
                    <div className={styles.actions}>
                      <Link href={task.href} className={styles.start}>
                        시작하기
                      </Link>
                      <label htmlFor={checkboxId} className={styles.doneLabel}>
                        <Checkbox
                          id={checkboxId}
                          checked={done}
                          onChange={() => toggleTestTaskDone(task.id)}
                        />
                        완료했어요
                      </label>
                    </div>
                  </div>
                </li>
              );
            })}
          </ol>

          <TextButton tone="neutral" className={styles.switch} onClick={handleSwitchAccount}>
            다른 계정으로 로그인
          </TextButton>

          {bugReports.length > 0 && (
            <section className={styles.reports} aria-labelledby="test-bug-reports-title">
              <h2 id="test-bug-reports-title" className={styles.reportsTitle}>
                이 기기에서 보낸 버그 신고
              </h2>
              <ul className={styles.reportList}>
                {bugReports.map((report) => (
                  <li key={report.id} className={styles.report}>
                    <p className={styles.reportMeta}>
                      <span>{bugSeverityLabel(report.severity)}</span>
                      <time dateTime={report.createdAt}>
                        {dayjs(report.createdAt).format("M/D HH:mm")}
                      </time>
                    </p>
                    <p className={styles.reportPath}>{report.path}</p>
                    <p className={styles.reportMessage}>{report.message}</p>
                  </li>
                ))}
              </ul>
            </section>
          )}
        </section>
      ) : (
        <TestAccountLoginForm onLoggedIn={handleLoggedIn} />
      )}
    </main>
  );
}
