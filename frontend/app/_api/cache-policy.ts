// 쿼리 캐시 단계(blueprint §5 캐싱, docs/agent/frontend-performance.md §3).
// 데이터가 얼마나 자주 바뀌는지와 누구 데이터인지로 단계를 고르고, 쿼리에는 숫자 대신 이 이름을 쓴다.
// 프론트는 Spring API를 브라우저에서 부르므로 Next fetch 캐시(force-cache·revalidate)가 아니라 TanStack Query의
// staleTime(이 시간 동안은 다시 받지 않음)과 무효화(invalidateQueries)로 캐시를 다룬다.

export const STALE_TIME = {
  /** 1단계 거의 안 바뀌는 공용 데이터(단위 사전 등). 바뀌는 쪽에서 무효화한다 */
  static: 10 * 60 * 1000,
  /** 2단계 주기적으로 바뀌는 공용 데이터(금주의 레시피 등). 이 주기 안의 차이는 받아들인다 */
  periodic: 5 * 60 * 1000,
  /** 3단계 열 때마다 서버 상태가 필요한 개인·실시간 데이터(알림 목록, 폐기 내역, 공유 글 상세) */
  realtime: 0,
  /** 3단계 중 같은 화면에서 두 곳이 함께 읽는 자주 바뀌는 개인 데이터(식단표 달력). 화면 안 중복 요청만 막는다 */
  short: 30 * 1000,
  /** 4단계 기본값: 일반 개인 데이터와 검색·필터 목록(조건은 쿼리 키에 넣는다). QueryClient 기본값 */
  default: 60 * 1000,
} as const;
