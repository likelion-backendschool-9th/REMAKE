"use client";

import { Spinner } from "@/components/Spinner/Spinner";
import { TextButton } from "@/components/TextButton/TextButton";
import { cx } from "@/lib/cx";

import { type LoadMoreOptions, useLoadMore } from "./hook";

import styles from "./loadMore.module.css";

type LoadMoreProps = LoadMoreOptions & {
  /** 다음 페이지를 못 받았을 때 문구 */
  errorMessage?: string;
  className?: string;
};

/**
 * 무한 스크롤 목록 끝(공용). 목록 맨 아래에 둔다(첫 페이지를 받은 뒤에만).
 * - 다음 페이지가 있으면: 화면 끝에 가까워질 때 자동으로 받고, 받는 동안 작은 스피너(Spinner 24)
 * - 다음 페이지를 못 받으면: 문구와 "다시 불러오기". 자동으로 되풀이하지 않는다
 * - 마지막 페이지면: 아무것도 그리지 않는다
 * - 목록 끝에서 손가락으로 더 당기면(터치, automatic일 때) 화면이 고무줄처럼 따라 올라오고 스피너가 커지며 나타난다.
 *   손을 떼면 튕기며 돌아오고, 충분히 당겼으면 다음 페이지를 받는다(실패했던 페이지면 다시 받는다).
 *   문서가 스크롤되지 않으면(어드민 OverlayScroll) 당기지 않는다. hook.ts의 usePullToLoad
 * - 받기 시작하면 스피너가 살짝 튀어 오르듯 나타난다. 움직임 줄이기 설정이면 당기기·튀어 오르기 모두 없다
 * 화면 쪽은 useInfiniteQuery에 app/_api/paging.ts의 FIRST_PAGE·getNextPageParam·flattenPages(select)를 쓰고, 이 컴포넌트에 결과를 넘긴다.
 */
export function LoadMore({
  errorMessage = "목록을 더 불러오지 못했어요",
  className,
  ...options
}: LoadMoreProps) {
  const { automatic = true } = options;
  // ref는 따로 꺼낸다. 한 객체로 받으면 react-hooks/refs가 렌더 중 ref 접근으로 본다
  const { rootRef, hasNextPage, isFetchingNextPage, isFetchNextPageError, loadNext } =
    useLoadMore(options);

  if (!hasNextPage) return null;

  // status는 srOnly에만 두고, 실패 alert와 live region이 겹치지 않게 한다. 문구만 바꿔 스크린 리더가 읽게 한다
  return (
    <div ref={rootRef} className={cx(styles.root, className)}>
      {isFetchNextPageError && !isFetchingNextPage ? (
        <div className={styles.error} role="alert">
          <p className={styles.message}>{errorMessage}</p>
          <TextButton tone="neutral" onClick={loadNext}>
            다시 불러오기
          </TextButton>
        </div>
      ) : // 받기 전(화면 끝에 닿기 전)에도 자리를 잡아 두어, 받기 시작할 때 목록 높이가 덜 출렁이게 한다
      isFetchingNextPage ? (
        <span className={styles.enter}>
          <Spinner label={null} />
        </span>
      ) : !automatic ? (
        <TextButton tone="neutral" disabled={isFetchingNextPage} onClick={loadNext}>
          더 보기
        </TextButton>
      ) : (
        // 당기는 동안만 보이는 스피너(--pull-progress 0~1에 따라 커지며 나타남)
        <span className={styles.pull} aria-hidden="true">
          <Spinner label={null} />
        </span>
      )}
      <span className={styles.srOnly} role="status">
        {isFetchingNextPage ? "불러오는 중" : ""}
      </span>
    </div>
  );
}
