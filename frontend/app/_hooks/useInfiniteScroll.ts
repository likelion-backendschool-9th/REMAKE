"use client";

import { useEffect, useState } from "react";

type UseInfiniteScrollOptions = {
  /** 받을 다음 페이지가 있는지(useInfiniteQuery의 hasNextPage) */
  hasNextPage: boolean;
  /** 다음 페이지를 받는 중인지(isFetchingNextPage) */
  isFetchingNextPage: boolean;
  /** 다음 페이지 받기(fetchNextPage) */
  fetchNextPage: () => unknown;
  /** true면 자동으로 받지 않는다. 다음 페이지가 실패했을 때 넘겨서 같은 요청을 계속 되풀이하지 않게 한다 */
  disabled?: boolean;
  /** 화면 끝에 닿기 전 얼마나 미리 받을지. 기본 200px */
  rootMargin?: string;
};

/**
 * 무한 스크롤. 목록 끝에 둔 표시(돌려주는 ref를 붙인 요소)가 화면에 가까워지면 다음 페이지를 받는다.
 * 받는 중·끝·꺼짐(disabled)이면 받지 않는다. 한 페이지를 받은 뒤에도 표시가 여전히 보이면(목록이 짧을 때) 다시 받는다:
 * 상태가 바뀔 때마다 관찰을 새로 시작해서, 처음 관찰할 때의 보임 여부로 다시 판단하기 때문이다.
 * 보통은 이 훅을 직접 쓰지 않고 app/_components/LoadMore를 목록 끝에 둔다.
 */
export function useInfiniteScroll({
  hasNextPage,
  isFetchingNextPage,
  fetchNextPage,
  disabled = false,
  rootMargin = "200px",
}: UseInfiniteScrollOptions) {
  const [node, setNode] = useState<Element | null>(null);

  useEffect(() => {
    if (!node || !hasNextPage || isFetchingNextPage || disabled) return;
    // IntersectionObserver가 없는 오래된 브라우저(iOS 12.1 미만 등)는 자동으로 받지 않는다
    if (typeof IntersectionObserver === "undefined") return;
    const observer = new IntersectionObserver(
      (entries) => {
        if (!entries.some((entry) => entry.isIntersecting)) return;
        // 받는 중 상태로 바뀌기 전에 다시 불리지 않게 바로 관찰을 멈춘다(끝나면 위 상태가 바뀌어 다시 관찰)
        observer.disconnect();
        void fetchNextPage();
      },
      { rootMargin },
    );
    observer.observe(node);
    return () => observer.disconnect();
  }, [node, hasNextPage, isFetchingNextPage, disabled, fetchNextPage, rootMargin]);

  return setNode;
}
