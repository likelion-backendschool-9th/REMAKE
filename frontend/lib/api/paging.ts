// 페이지 목록 공통 값(api-summary "Paging": ?page=0&size=20 → { content, page, size, totalElements, hasNext }).
// 무한 스크롤 목록은 TanStack Query useInfiniteQuery에 아래 값을 넣고, 목록 끝에 components/LoadMore를 둔다.
//
// 예:
//   useInfiniteQuery({
//     queryKey: ...,
//     initialPageParam: FIRST_PAGE,
//     getNextPageParam,
//     queryFn: async ({ pageParam }) =>
//       unwrap(await api.GET(path, { params: { query: { page: pageParam, size: PAGE_SIZE } } })),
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
