import { debounce, parseAsString, parseAsStringLiteral, useQueryStates } from "nuqs";

import type { UserFilter } from "../_lib/users";

/** 입력하는 동안 주소가 글자마다 바뀌지 않게, 화면 값은 바로 바꾸고 주소는 잠시 멈췄을 때 바꾼다 */
const TYPING_URL_UPDATE = { limitUrlUpdates: debounce(300) };

/**
 * 사용자 관리의 필터(전체·제재 중)와 회원 번호 검색을 주소(?filter=SANCTIONED&userId=10087)에 둔다.
 * 기본값이면 주소에서 뺀다. 목록 화면과 컨테이너가 같은 값을 읽는다.
 * 이 훅을 쓰는 화면은 주소 값을 읽으므로 page에서 Suspense로 감싼다(cacheComponents)
 */
export function useUserListQueryState(defaults: { filter?: UserFilter; search?: string } = {}) {
  const [query, setQuery] = useQueryStates(
    {
      filter: parseAsStringLiteral(["ALL", "SANCTIONED"] as const).withDefault(
        defaults.filter ?? "ALL",
      ),
      userId: parseAsString.withDefault(defaults.search ?? ""),
    },
    { history: "replace" },
  );

  return {
    filter: query.filter,
    userId: query.userId,
    setFilter: (filter: UserFilter) => void setQuery({ filter }),
    setUserId: (userId: string) => void setQuery({ userId }, TYPING_URL_UPDATE),
  };
}
