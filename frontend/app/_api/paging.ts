// 페이지 목록 공통 값(api-summary "Paging": ?page=0&size=20 → { content, page, size, totalElements, hasNext }).
// 무한 스크롤 목록은 TanStack Query useInfiniteQuery에 아래 값을 넣고, select에서 flattenPages로 이어 붙인 뒤
// 목록 끝에 app/_components/LoadMore를 둔다. 화면 전체 오류는 캐시가 없을 때만(isError && data === undefined).
//
// 예:
//   useInfiniteQuery({
//     queryKey: ...,
//     initialPageParam: FIRST_PAGE,
//     getNextPageParam,
//     queryFn: async ({ pageParam }) =>
//       unwrap(await api.GET(path, { params: { query: { page: pageParam, size: PAGE_SIZE } } })),
//     select: (data) => flattenPages(data.pages, (p) => p.content.map(toItem), (item) => item.id),
//   })

/** 서버 페이지는 0부터 센다 */
export const FIRST_PAGE = 0;
/** 한 번에 받는 개수. 서버 기본값과 같다 */
export const PAGE_SIZE = 20;

/** 페이지 응답 중 다음 페이지를 정하는 데 쓰는 값 */
export type PageInfo = { page: number; hasNext: boolean };

/** 다음에 받을 페이지 번호. 마지막 페이지면 undefined(TanStack Query가 hasNextPage를 false로 둔다) */
export function getNextPageParam(lastPage: PageInfo): number | undefined {
  return lastPage.hasNext ? lastPage.page + 1 : undefined;
}

/**
 * 무한 쿼리 페이지를 이어 붙인다.
 * 페이지를 받는 사이에 앞쪽 목록이 밀려 같은 항목이 다시 오면(offset 페이징) 처음 것만 남긴다.
 */
export function flattenPages<P, T>(
  pages: P[],
  getItems: (page: P) => T[],
  getId: (item: T) => number | string,
): T[] {
  const seen = new Set<number | string>();
  const result: T[] = [];
  for (const page of pages) {
    for (const item of getItems(page)) {
      const id = getId(item);
      if (seen.has(id)) continue;
      seen.add(id);
      result.push(item);
    }
  }
  return result;
}
