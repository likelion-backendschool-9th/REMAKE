# 프론트엔드 성능·캐싱 규칙

`frontend/`를 고칠 때 따르는 성능·캐싱 규칙입니다. 첫 로딩, 체감 속도, 캐싱, 이벤트, 긴 목록, 미디어·번들의 6개 영역을 이 프로젝트 구조에 맞게 정리했습니다.

- 브라우저가 TanStack Query로 Spring API를 부릅니다.
- Server Actions와 서버 쪽 백엔드 호출을 쓰지 않습니다([블루프린트](./frontend-blueprint.md) §1, §5).
- 백엔드 데이터에는 Next fetch 캐시가 적용되지 않습니다.

규칙의 요약은 블루프린트 §5(데이터)와 §12(성능)에 있습니다. 이 문서는 그 이유와 예시, 리뷰 체크리스트를 더합니다.

에이전트용 영어 원문: [`docs/agent/frontend-performance.md`](../agent/frontend-performance.md)

성능을 바꾸는 작업은 바꾸기 전과 후를 꼭 잽니다(§7).

## 1. 첫 로딩과 렌더링 (코드 분할·스트리밍)

### 적용 기준

- **Server Component와 Client Component**: `page.tsx`와 레이아웃은 Server Component로 둡니다. `page.tsx`는 `metadata`를 내보내고 클라이언트 컨테이너 하나를 그립니다. `"use client"`는 그 컨테이너나 그 아래에 붙입니다.
- **`next/dynamic`**: 첫 화면에 보이지 않고 사용자가 누른 뒤나 드문 조건에서만 쓰는 코드는 `next/dynamic`(`ssr: false`)이나 `import()`로 불러옵니다. 예: 모달, 바텀시트 내용, 코치 마크, 버튼으로 시작하는 흐름(`QuickRecipeFlow`, `CoachMark`), 누른 뒤에 쓰는 라이브러리(`heic-to`).
- **배포 안전**: `next/dynamic`의 불러오기 함수는 모두 `reloadOnImportError`(`app/_lib/lazy-import.ts`)로 감쌉니다. Blue/Green 배포 뒤에는 이전 슬롯이 꺼져, 열어 둔 화면이 요청하는 옛 조각 주소가 404가 됩니다. Next는 화면 이동은 새로고침으로 복구하지만 지연 로딩은 복구하지 않고, `app/error.tsx`의 "다시 시도하기"도 같은 주소를 다시 요청합니다. 이 함수는 페이지를 한 번 새로고침하고, 10초 안에 다시 실패하거나 오프라인이면 오류 경계로 던집니다. `pnpm lint`가 이를 강제합니다. 첫 인자가 `reloadOnImportError(...)`가 아닌 `dynamic(...)` 호출은 오류입니다(`eslint.config.mjs`의 `no-restricted-syntax`).
- **`<Suspense>`**: `usePathname`, `useSearchParams` 같은 요청 시점 값을 읽는 컴포넌트는 `<Suspense>`로 감쌉니다. `cacheComponents`가 요구합니다. `app/user/layout.tsx`를 참고하세요.
- **로딩 화면**: 데이터는 브라우저에서 받으므로 화면이 `query.isPending` 동안 직접 `Skeleton`(`app/_components/Skeleton`)을 그립니다. 라우트 `loading.tsx`는 그 구간이 서버를 기다릴 때만 둡니다. 지금은 관리자 라우트 두 곳에만 있습니다.
- **첫 큰 글자가 기다리는 데이터**: 쿼리는 하이드레이션이 끝난 뒤(효과 단계)에야 요청을 보냅니다. 그래서 그 응답을 기다리는 글자가 LCP가 되면, LCP는 하이드레이션에 왕복 한 번을 더한 만큼 기다립니다. 한 쿼리가 여러 화면에서 이런 글자를 채운다면 앱 모듈을 읽을 때, 즉 하이드레이션 전에 시작합니다. 화면이나 컴포넌트 모듈은 늦습니다. 하이드레이션 도중에 실행됩니다. 상단 탭 화면 5개의 알림 띠(API 43)는 `prefetchNoticeSummaryOnFirstLoad`(`app/_lib/early-notice-summary.ts`, `app/_providers/app-providers.tsx` 모듈 최상단에서 부름)가 이렇게 합니다. 요청은 공통 API 클라이언트로 보내고, 결과는 메모리 QueryClient에만 둡니다(§3). 컴포넌트는 하이드레이션이 끝날 때까지 서버 HTML 모양(스켈레톤)을 유지합니다(서버 스냅샷이 `false`인 `useSyncExternalStore`). 그러지 않으면 하이드레이션 중에 도착한 값 때문에 첫 클라이언트 그림이 서버 HTML과 달라집니다.
- **주소에 든 값**: 서버 `page.tsx`에서 `searchParams`를 읽으면 응답 전체가 요청 시점 렌더(`Cache-Control: no-store`)가 됩니다. 서버가 요청마다 그리고, bfcache에 들어가지 못하며, 그 화면으로 가는 클라이언트 이동은 매번 서버 왕복을 기다립니다. 값은 `<Suspense>` 안에서 `useSearchParams`로 브라우저에서 읽어 화면을 정적으로 둡니다. 그러면 그 경계 아래 내용은 정적 HTML에서 빠지고 하이드레이션 뒤에야 그려지므로, 그 데이터는 하이드레이션 전에 시작합니다(앞 항목). 식단표가 이렇게 합니다. `MealPlanFromQuery`가 `?mealPlanId=`를 읽고, `prefetchMealPlanOnFirstLoad`(`app/user/meal-plan/calendar/_lib/early-meal-plan.ts`)가 이번 달 달력(API 39)과 오늘 식단(API 40)을 함께 시작합니다. 처음 열기도 함께 잽니다. 미리 시작하지 않았을 때는 정적 식단표의 내용이 0.2초 늦게 보였습니다(4/4, 2026-12-17).

### 구현 표준

누른 뒤에 여는 코드 불러오기:

```tsx
import dynamic from "next/dynamic";

import { reloadOnImportError } from "@/lib/lazy-import";

// "레시피"를 눌렀을 때만 쓰는 확인 모달·생성 흐름
const loadQuickRecipeFlow = () =>
  import("../QuickRecipeFlow/QuickRecipeFlow").then((mod) => mod.QuickRecipeFlow);
const QuickRecipeFlow = dynamic(reloadOnImportError(loadQuickRecipeFlow), { ssr: false });

// 선택: 누르기 직전(마우스 올리기, 누르기 시작, 초점)에 미리 받기 시작한다.
// 미리 받기 실패는 무시한다. 누를 때 감싼 함수로 다시 받는다
const arm = () => {
  loadQuickRecipeFlow().catch(() => {});
};
```

처음 열 때 붙이고, 그 뒤에는 붙여 둡니다. 닫기 정리(`useDialogLayer`)가 전과 같이 돕니다(`CoachMarkHost`).

```tsx
const [hasOpened, setHasOpened] = useState(isOpen);
if (isOpen && !hasOpened) setHasOpened(true);
if (!hasOpened) return null;
return <CoachMark isOpen={isOpen} onClose={handleClose} />;
```

로딩 상태는 컨테이너에서 그립니다.

```tsx
if (query.isPending) {
  return (
    <div className={styles.list} aria-busy="true">
      <Skeleton width="100%" height="4.375rem" />
      <Skeleton width="100%" height="4.375rem" />
    </div>
  );
}
```

### 안티 패턴

- `page.tsx`나 레이아웃의 `"use client"`. 트리 전체가 클라이언트 번들로 갑니다.
- 서버 `page.tsx`에서 `params`나 `searchParams` 읽기. 응답 전체가 요청 시점 렌더(`no-store`)가 됩니다. 서버가 요청마다 그리고, bfcache에 들어가지 못하며, 목록에서 누르면 서버 왕복을 기다린 뒤에야 화면이 쿼리를 시작합니다. 대신 브라우저에서 읽습니다(blueprint §3 6번, 예: `RecipeDetailFromRoute`). 2026-12-18 측정(느린 4G, CPU 4배, 각 6쌍)에서 레시피·영수증·공유 레시피 상세로 가는 이동이 0.45~0.6초 줄었고, 상세 화면 처음 열기는 달라지지 않았습니다. 그 `Suspense` 아래 내용은 정적 HTML에서 빠지므로, 진입 화면은 처음 열기도 함께 잽니다. 데이터를 하이드레이션 전에 시작해야 할 수도 있습니다.
- 라이브러리 전체를 첫 로딩에 붙잡아 두는 모듈 맨 위 값. #537에서는 쓰지 않는 `z.object` 스키마 때문에 장바구니에 zod 전체(약 33 KB gzip)가 실렸습니다.
- 첫 화면에 보이는 내용을 `next/dynamic`으로 불러오기. LCP 전에 요청이 하나 늘고 레이아웃이 밀릴 수 있습니다.
- 그려 두고 숨긴 요소에 무거운 마크업 두기. 서버 HTML에는 그대로 들어갑니다. 닫힌 빠른 사용 메뉴의 외곽선 아이콘 4개(인라인 SVG)가 탭 화면 HTML의 약 40%(gzip)였습니다. 지금은 버튼에 처음 올리거나 누르거나 초점이 갈 때 그리고, 그전에는 같은 크기 빈 칸을 둡니다.
- 사용자가 볼 수 없는 요소를 위해 마운트할 때 무거운 작업하기. #537에서는 닫힌 빠른 사용 메뉴가 탭 화면마다 리퀴드 글라스 지도 4개를 만들었습니다.
- 화면이 뜬 뒤 보이는 글자 요소를 새 요소로 바꾸기(`key`를 바꾸거나 새로 마운트). 새 요소가 더 크면 브라우저가 새 LCP 후보로 기록해, 아무것도 누르지 않은 화면의 LCP가 늦게 잡힙니다. 알림 띠가 10초마다 이렇게 해서, 실제 스로틀링 Lighthouse에서 식단표 LCP가 약 20초로 나왔습니다. 같은 요소의 글자만 바꾸고 애니메이션은 `element.animate`로 다시 틉니다.

### PR 리뷰 체크리스트

- [ ] `page.tsx`와 레이아웃에 `"use client"`가 없다.
- [ ] `page.tsx`가 `params`나 `searchParams`를 읽지 않는다(결제 `authKey` 같은 한 번 쓰는 키는 예외).
- [ ] 첫 화면에 보이지 않는 새 모달·시트·흐름은 `next/dynamic`이나 `import()`로 불러온다.
- [ ] `next/dynamic`의 불러오기 함수는 모두 `reloadOnImportError`로 감쌌다.
- [ ] 공용 레이아웃(`app/layout.tsx`, `app/user/layout.tsx`, `app/_providers/`)에 새 모듈 맨 위 작업이나 import가 없다. 모든 화면에서 불러온다. 예외는 `app/_providers/app-providers.tsx` 모듈 최상단의 첫 로딩 미리 요청 `prefetchNoticeSummaryOnFirstLoad`와 `prefetchMealPlanOnFirstLoad`다(각각 주소 비교 한 번, 새 의존성 없음. 식단표 쪽은 모든 화면의 첫 로딩 JS를 gzip 0.4~0.5KB 늘리고, `app/_lib`가 특정 화면을 모르도록 식단표 라우트 폴더에 둔다. blueprint §3 4번). 화면 컴포넌트 모듈은 하이드레이션 도중에 실행되므로, 같은 호출을 탭 헤더 모듈에 두면 요청이 띠가 보이기 0.3~0.6초 전에야 출발했다(이 위치에서는 2.4~4.0초 전, 6쌍, 2026-12-17).
- [ ] 공용 레이아웃이나 큰 의존성이 바뀌면 `pnpm next analyze`로 첫 로딩 JS를 확인했다.

## 2. 체감 속도 (낙관적 업데이트·미리 받기)

### 낙관적 업데이트 적용 기준

다음을 모두 만족할 때만 씁니다.

- 한 번 누르면 값이 바뀌고, 서버가 답하기 전에 결과를 알 수 있다(저장/저장 취소, 즐겨찾기, 하트, 읽음). 사용자가 고른 행을 지우는 삭제도 지울 행을 화면이 알므로 여기에 든다(장바구니 선택 삭제, 식단 칸 삭제).
- 실패가 드물고, 사용자가 이미 본 부수 효과 없이 되돌릴 수 있다.
- 화면이 그 자리에 머문다.

다음에는 쓰지 않습니다.

- 서버가 만드는 결과: AI 생성, OCR, 영수증 등록.
- 서버가 개수를 정하는 변경: 레시피 저장·저장 취소 때 장바구니에 함께 담기거나 지워지는 행 수, 장바구니 재료를 냉장고로 옮기기(옮겨진 행을 서버가 정함).
- 확인을 묻거나 다른 화면으로 옮기는 삭제.
- 결제.

지금 낙관적 업데이트를 쓰는 곳:

- `useSaveRecipeMutation`, `useUnsaveRecipeMutation`, `useToggleFavoriteMutation`(`app/_hooks/recipes.ts`)
- `useSharedRecipeSaveMutation`(`app/user/recipe/shared-recipes/[id]/_components/SharedRecipeDetailContainer/hook.ts`)
- `useMarkNotificationReadMutation`(`app/user/notification/notifications/_components/NotificationsScreen/hook.ts`)
- `useCartMutation`의 선택 삭제(`app/user/cart/cart-items/_components/CartContainer/hook.ts`). 냉장고로 옮기기는 응답 뒤에 바꿉니다. 실패하면 행과 함께 선택·삭제 모드도 누르기 전으로 되돌립니다.
- `useDeleteMealSlotMutation`(`app/user/meal-plan/calendar/_components/MealPlanContainer/hook.ts`). 그날 마지막 칸이면 달력의 식단 있는 날 표시도 함께 바꾸고 되돌립니다.

### 구현 표준 (TanStack Query)

낙관적 업데이트는 변경 훅 안에서 `onMutate` / `onError` / `onSuccess`로 씁니다.

```ts
export function useToggleFavoriteMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (variables: ToggleFavoriteVariables) => {
      /* PUT 또는 DELETE /api/v1/user/saved-recipes/{recipeId}/favorite */
    },
    onMutate: async (variables) => {
      // 1. 이미 나가 있는 재조회가 새 값을 덮어쓰지 않게 멈춘다
      await queryClient.cancelQueries({ queryKey: recipeKeys.savedAll() });
      // 2. 바뀌는 항목만 고친다
      patchSavedListFavorite(queryClient, variables.recipeId, variables.favorite);
    },
    onError: (_error, variables) => {
      // 3. 그 항목만 되돌린다. 목록 스냅숏 전체로 되돌리면 그사이 받은 페이지가 사라진다
      patchSavedListFavorite(queryClient, variables.recipeId, !variables.favorite);
    },
    onSuccess: (data, variables) => {
      // 4. 서버 응답 값으로 맞춘 뒤 다시 받는다
      patchSavedListFavorite(queryClient, variables.recipeId, data.favorite);
      void queryClient.invalidateQueries({ queryKey: recipeKeys.savedAll() });
    },
  });
}
```

- 이전 값을 변수로 알 수 없으면 `onMutate`에서 돌려주고 `onError`에서 되살립니다. 예를 들어 `patchRecipeSaveState`는 이전 `saved`와 `favorite`을 돌려줍니다.
- 요청 중에는 버튼을 계속 막아 둡니다(블루프린트 §5 중복 제출, #444). 보이는 값만 먼저 바뀝니다.
- 실패는 화면이 자기 `onError`에서 평소처럼 알립니다. `getErrorMessage` 토스트와 `trackErrorShown`을 씁니다.
- 오류가 이미 원하는 상태라는 뜻이면 되돌리지 않습니다. 예를 들어 저장 취소의 `SAVED_RECIPE_NOT_FOUND`는 이미 저장이 취소된 상태입니다.

### 미리 받기 기준

- `<Link>`의 미리 받기는 기본값으로 둡니다. `partialPrefetching: true`라서 Next는 링크가 화면에 들어오면 대상 라우트의 앱 셸을 미리 받습니다. 탭·헤더 링크는 이것으로 빠르게 이동합니다.
- 잘 쓰지 않고 평소 흐름 밖에 있는 라우트로 가는 링크에는 `prefetch={false}`를 씁니다. App Router에서는 화면에 보일 때와 마우스를 올릴 때 모두 미리 받지 않고, 누른 뒤에 불러옵니다.
- 미리 받기를 바꾸기 전에 잽니다. #537에서 빠른 사용 메뉴의 숨은 링크 미리 받기를 미뤘더니 어떤 화면은 빨라지고 어떤 화면은 느려져 되돌렸습니다.
- `queryClient.prefetchQuery`는 다음 화면으로 갈 가능성이 아주 높을 때만 씁니다. #537에서 쿼리를 더 일찍 시작해도 simulate LCP는 좋아지지 않았습니다. 실제 스로틀링에서는 알림 요약을 하이드레이션 전에 시작하자 좋아졌습니다(§1 "첫 큰 글자가 기다리는 데이터"). 이 규칙은 지금 화면이 아니라 다음 화면 이야기입니다.

### 안티 패턴

- 백엔드 변경에 Server Actions나 폼 `action`과 `useOptimistic`을 쓰기. 비즈니스 로직은 Spring에 있습니다(블루프린트 §1).
- `onError`에서 무한 스크롤 목록 스냅숏 전체로 되돌리기.
- `cancelQueries` 없이 낙관적 업데이트하기. 먼저 시작된 재조회가 새 값을 덮어씁니다.
- 서버가 정하는 결과(레시피 저장으로 담기는 장바구니 행 수, 냉장고로 옮겨지는 행)나 다른 화면으로 옮기는 동작에 낙관적 업데이트 쓰기.
- 요청 중에 다시 누를 수 있게 두기. 서로 어긋난 요청이 나갑니다.
- 모든 링크에 `prefetch={true}`를 붙이거나 `router.prefetch`를 반복문으로 부르기.

### PR 리뷰 체크리스트

- [ ] 낙관적 업데이트는 위 토글 경우에만 썼다.
- [ ] `onMutate`가 바꾸기 전에 관련 쿼리를 취소한다.
- [ ] `onError`는 바꾼 항목만 되돌리고, 화면이 오류를 알린다.
- [ ] `onSuccess`가 서버 값을 반영하고 관련 키를 무효화한다.
- [ ] 요청 중에는 버튼이 막혀 있다.
- [ ] 미리 받기를 바꿨다면 전후 측정값이 있다.

## 3. 데이터 캐싱과 재검증

Next fetch 캐시(`force-cache`, `revalidate`, `revalidateTag`, `no-store`)는 여기에 적용되지 않습니다.

- 서버 데이터는 브라우저에서 TanStack Query로 받습니다.
- `cacheComponents`가 켜져 있어 라우트 구간 설정이 무시됩니다(블루프린트 §7).
- 서비스 워커는 `/api/` 응답을 저장하지 않습니다(`app/sw.ts`, `NetworkOnly`).

대신 `staleTime` 단계로 캐시합니다. 단계는 `app/_api/cache-policy.ts`의 `STALE_TIME` 상수이고, 무효화와 함께 씁니다.

### 적용 기준 (4단계)

| 단계 | 데이터 | 설정 | 예 |
| --- | --- | --- | --- |
| 1. 고정 | 거의 안 바뀌고 모두에게 같음 | `STALE_TIME.static`(10분). 바뀌는 곳에서 무효화 | 재료 단위 사전 |
| 2. 주기 | 정해진 주기로 바뀌는 공용 데이터 | `STALE_TIME.periodic`(5분) | 금주의 레시피 |
| 3. 실시간 | 열 때마다 최신이어야 하는 개인 데이터, 서버가 고정하는 순서 | `STALE_TIME.realtime`(0), 흔히 `gcTime: 0`과 함께. 랭킹은 기본 `gcTime` 5분 사용(#742) | 알림 목록, 폐기 내역, 공유 레시피 상세, 랭킹(#742 예외) |
| 3. 실시간(짧게) | 자주 바뀌지만 한 화면의 두 곳이 같이 읽음 | `STALE_TIME.short`(30초) | 식단표 달력 |
| 4. 기본 | 그 밖의 개인 데이터, 검색·필터 목록 | `STALE_TIME.default`(60초, QueryClient 기본값). 조건은 모두 queryKey에 | 냉장고, 장바구니, 저장 레시피, 영수증 |

규칙:

- 모든 변경 요청은 영향받는 쿼리를 무효화합니다. 다른 도메인(장바구니, 알림 요약)도 포함합니다. `revalidateTag`를 대신합니다.
- 요청 조건(필터, 정렬, 검색어, 월)은 모두 queryKey에 넣습니다. 조건을 `queryFn` 안에서만 읽지 않습니다.
- `gcTime: 0`은 두 경우에 씁니다.
  - 다시 열면 0페이지부터 시작해야 하는 목록(알림).
  - 이전 성공 결과를 보이면 안 되는 상세(공유 레시피 상세).
- 랭킹 예외(#742): 비활성 페이지는 QueryClient의 기본 메모리 캐시 보관 시간인 5분 동안 유지해 상세 복귀와 레시피 홈에서 재진입할 때 추가 조회한 행을 재사용합니다(2026-12-09 사용자 결정). 상세 복귀에서는 Next의 스크롤 복원도 지원하며, 홈에서 재진입할 때 같은 스크롤 위치까지 보장하지는 않습니다. 캐시가 정리되거나 새로고침하면 첫 페이지부터 시작합니다. `staleTime: 0`, 일반 재조회, 접근 불가로 확인된 글 제거는 유지하고 검색·정렬 조건별 쿼리 키는 구분합니다.
- 개인 데이터는 메모리의 QueryClient에만 둡니다. `localStorage`나 IndexedDB에 저장하지 않고, 서비스 워커로 캐시하지 않습니다.
- 쿼리의 단계를 바꾸는 것은 정책 변경입니다. 이유를 커밋 본문과 쿼리 주석에 적습니다.

### 구현 표준

```ts
import { STALE_TIME } from "./cache-policy";

export function useWeeklyTopQuery() {
  const week = useKstWeek();
  return useQuery({
    // 키에 KST 주를 넣어 새 주에 지난 주 캐시를 쓰지 않는다(#730)
    queryKey: sharedRecipeKeys.weeklyTop(week),
    enabled: week !== null,
    queryFn: async ({ signal }) =>
      unwrap(await api.GET("/api/v1/user/shared-recipes/weekly-top", { signal })),
    staleTime: STALE_TIME.periodic,
  });
}
```

### 안티 패턴

- `staleTime`에 숫자 그대로 쓰기(`staleTime: 300000`).
- 클라이언트 코드나 Route Handler에서 `fetch(url, { cache: "force-cache" })`, `next: { revalidate }`, `revalidateTag`로 백엔드 데이터를 캐시하기.
- 개인 데이터에 `staleTime: Infinity`.
- 서버 데이터를 Zustand나 컴포넌트 상태에 복사해 캐시처럼 쓰기.
- 언마운트할 때 `resetQueries`. 관찰자가 붙어 있는 동안 다시 받습니다(블루프린트 §5 페이지 목록).

### PR 리뷰 체크리스트

- [ ] `staleTime`은 `STALE_TIME`을 쓰고, 단계가 표와 맞다.
- [ ] 변경 요청마다 다른 도메인을 포함해 영향받는 키를 모두 무효화한다.
- [ ] queryKey에 요청 조건이 모두 들어 있다.
- [ ] 백엔드 데이터에 Next fetch 캐시 옵션을 쓰지 않는다.

## 4. 이벤트·네트워크 최적화 (디바운스·스로틀)

### 적용 기준

- **디바운스**: 사용자가 입력해 요청에 들어가는 글자(검색어, `?q=`)는 queryKey에 넣기 전에 `useDebounce`(`app/_hooks/useDebounce.ts`, 300 ms)를 거칩니다. 입력을 지웠을 때는 기다리지 않아도 됩니다.
- **스로틀**: 스크롤·크기 변경 이벤트를 시간으로 거르지 않습니다. 브라우저 관찰자를 씁니다.
  - 목록 끝: `IntersectionObserver`(`app/_hooks/useInfiniteScroll.ts`, `app/_components/LoadMore`).
  - 크기 변경: `ResizeObserver`. 작업은 `requestAnimationFrame`으로 한 프레임에 한 번만 합니다(`app/_components/LiquidGlass/useLiquidGlass.tsx`).
  - 연속 누르기: 요청 중 버튼을 막습니다(#444). 스로틀을 쓰는 경우가 아닙니다.
- `app/_hooks/useThrottle.ts`는 관찰자로 해결할 수 없는 실제 경우(포인터가 움직일 때마다 값 보내기 등)가 생길 때만 만듭니다. 아래 `requestAnimationFrame` 방식으로 만듭니다.

### 구현 표준

검색 디바운스:

```tsx
const [keyword, setKeyword] = useState("");
const debouncedKeyword = useDebounce(keyword);
const query = useQuery({
  queryKey: searchKeys.list(debouncedKeyword.trim()),
  queryFn: /* ... */,
});

return <input value={keyword} onChange={(event) => setKeyword(event.target.value)} />;
```

크기에 따른 작업은 한 프레임에 한 번만:

```ts
useEffect(() => {
  if (!element) return;
  let frame = 0;
  const observer = new ResizeObserver(() => {
    if (frame) return;
    frame = requestAnimationFrame(() => {
      frame = 0;
      measure(element);
    });
  });
  observer.observe(element);
  return () => {
    observer.disconnect();
    cancelAnimationFrame(frame);
  };
}, [element]);
```

### 안티 패턴

- 글자를 칠 때마다 요청하기.
- queryKey에 들어가는 값이 아니라 입력창에 보이는 값을 디바운스하기. 입력이 늦게 따라옵니다.
- 목록 끝을 알려고 `window.addEventListener("scroll", ...)` 쓰기.
- 레이아웃을 읽는 코드를 `setTimeout` 스로틀로 감싸기.
- 디바운스·스로틀 때문에 lodash 같은 라이브러리 추가하기.

### PR 리뷰 체크리스트

- [ ] 입력한 글자는 `useDebounce`를 거쳐서만 queryKey에 들어간다.
- [ ] 목록 끝은 스크롤 이벤트가 아니라 `LoadMore` / `useInfiniteScroll`로 안다.
- [ ] 크기·스크롤에 따른 작업은 한 프레임에 한 번 이하로 돈다.

## 5. 긴 목록 (가상화·메모이제이션)

### 적용 기준

- **서버 페이지**: 페이지 API는 `useInfiniteQuery`와 `LoadMore`를 씁니다(페이지당 20개, 랭킹 10개; 블루프린트 §5).
- **나눠 그리기**: 서버가 한 번에 주지만 약 100줄 이상이 될 수 있는 목록은 `LoadMore`로 50줄씩 그립니다. 예: 폐기 내역(#561).
- **가상화**: `@tanstack/react-virtual`은 설치돼 있지 않습니다. 한 화면에 약 300줄 넘게 붙여 둬야 하고 나눠 그리기로는 안 될 때만 검토합니다. 라이브러리 추가는 팀 승인이 필요합니다(`frontend/AGENTS.md`). 알려진 후보: 냉장고 목록은 재료를 한 번에 모두 그립니다(테스트 계정은 300개).
- **메모이제이션**: 이 프로젝트는 React Compiler를 켜지 않았습니다(기대기 전에 `next.config.ts`를 확인).
  - 목록 전체를 도는 가공은 쿼리 `select`나 `query.data`를 키로 한 `useMemo`에서 합니다(예: `toSavedRecipeList`).
  - `useCallback`과 `memo`는 다시 그리는 비용을 쟀거나, 메모된 자식에 같은 값을 넘겨야 할 때만 씁니다.

### 구현 표준

서버가 한 번에 주는 목록 나눠 그리기(`DiscardedContainer`):

```tsx
const PAGE_SIZE = 50;
const [shown, setShown] = useState({ month: "", count: PAGE_SIZE });
// 달이 바뀌면 처음 50줄부터 다시 그린다
const visibleCount = data && shown.month === data.month ? shown.count : PAGE_SIZE;
const visibleItems = data ? data.items.slice(0, visibleCount) : [];

return (
  <>
    <ul className={styles.list}>
      {visibleItems.map((item) => (
        <DiscardedRow key={item.id} item={item} />
      ))}
    </ul>
    <LoadMore query={chunkQuery} />
  </>
);
```

줄마다의 대기 상태는 id `Set`으로 둬서 목록 자체를 새로 만들지 않습니다.

```tsx
const [pendingIds, setPendingIds] = useState<ReadonlySet<number>>(() => new Set());
<FavoriteButton disabled={pendingIds.has(row.recipeId)} />
```

### 안티 패턴

- 인덱스를 `key`로 쓰거나, 그릴 때마다 바뀌는 key 쓰기.
- 이미지가 든 줄 수천 개를 한 번에 붙이기.
- 잰 근거 없이 모든 핸들러를 `useCallback`으로, 모든 컴포넌트를 `memo`로 감싸기.
- 토글할 때마다 목록 전체를 상태에 새로 만들기.
- 승인 없이 가상화·목록 라이브러리 추가하기.

### PR 리뷰 체크리스트

- [ ] 목록마다 서버 페이지를 쓰거나, 한 번에 약 100줄 이하만 그린다.
- [ ] 줄 key는 서버 id다.
- [ ] 목록 전체를 도는 가공은 `select`나 `useMemo`에 있다.
- [ ] 새 메모이제이션에는 주석이나 PR에 이유가 있다.

## 6. 미디어·번들

### 적용 기준

이미지:

- 모든 이미지에 `next/image`를 씁니다. 사용자가 방금 고른 사진의 blob·object URL은 예외로 `<img>`를 씁니다.
- `sizes`를 꼭 지정하고, `width`/`height`를 주거나 비율이 고정된 상자에 넣어 레이아웃이 밀리지 않게 합니다.
- `priority`는 첫 화면 LCP 후보 이미지에만 붙입니다. 지금 쓰는 곳: 스플래시·로그인 로고, 영수증 상단 이미지, 냉장고 상단 이미지 앞 두 장, 공유 레시피 사진, About us 상단 이미지(오픈 그래프 이미지).
- `placeholder="blur"`는 정적으로 import한 로컬 이미지에만 됩니다(Next가 `blurDataURL`을 만듭니다). API로 받는 사용자 사진에는 blur 데이터가 없으므로 고정 상자에 `Skeleton` 배경을 보입니다.
- 사용자 사진은 업로드 전에 줄입니다(블루프린트 §12).

글꼴:

- 본문 Pretendard는 unicode-range로 나눈 묶음 CSS로 불러옵니다. 거의 모든 화면이 쓰는 묶음만 `next/font`로 미리 받습니다(`app/fonts/pretendard-preload.ts`, `pnpm gen:fonts`가 생성). 미리 받기 범위는 측정상 이득이 있을 때만 바꿉니다.
- 나머지 묶음의 `@font-face` CSS(`public/fonts/pretendard/pretendard.<해시>.css`, gzip 약 40KB)는 첫 그리기를 막으면 안 됩니다. `app/layout.tsx`가 import하지 않고, 미리 받기를 건 뒤 인라인 스크립트로 붙입니다(블루프린트 §6). 이 파일이나 첫 그리기에 필요 없는 큰 CSS를 `app/layout.tsx`에서 import하지 않습니다. import한 CSS 파일은 모든 화면에서 그리기를 막는 `<link>`가 됩니다.
- 로고 Gmarket Sans는 `next/font/local`로, 잘라낸 파일과 `preload: false`를 씁니다.

서드파티 스크립트:

- 지금은 없습니다. 분석은 자체 트래커로 보냅니다(블루프린트 §11).
- 필요해지면 먼저 물어봅니다. 외부 서비스가 늘고 개인 정보가 나갈 수 있습니다. 불러올 때는 `next/script`의 `strategy="lazyOnload"`를 씁니다(첫 상호작용 전에 돌아야 하면 `afterInteractive`).

모든 화면이 쓰는 라이브러리:

- 사용자가 스크롤하거나 누르기 전에는 결과가 보이지 않는 라이브러리는 공통 첫 로딩 JS에 넣지 않고 하이드레이션 뒤 `import()`로 받습니다. 받기 전과 받지 못했을 때(오프라인, 배포 직후 404)에도 화면이 동작하도록 CSS 대비책을 둡니다. 예: OverlayScrollbars(`app/_lib/overlay-scrollbar.ts`의 `loadOverlayScrollbars`, gzip 약 13KB, 2026-12-17에 모든 화면의 첫 로딩 JS에서 뺌). 붙기 전에는 `OverlayScroll` 상자가 기본 스크롤로 움직이고 기본 막대는 숨기며(`overlayScroll.module.css`의 `:not([data-overlayscrollbars-viewport])`), 문서는 브라우저 스크롤바를 씁니다.

### 구현 표준

```tsx
import Image from "next/image";

<div className={styles.photo}> {/* CSS Modules로 비율을 고정한 상자 */}
  <Image src={photoUrl} alt="" fill sizes="(max-width: 480px) 100vw, 480px" />
</div>;
```

```tsx
import Script from "next/script";

<Script src="https://example.com/widget.js" strategy="lazyOnload" />;
```

### 안티 패턴

- 서버 이미지에 그냥 `<img>` 쓰기.
- `sizes` 없는 `next/image`.
- 여러 이미지나 스크롤해야 보이는 이미지에 `priority`.
- Google Fonts `<link>`나 `@import`, 굵기마다 한글 전체가 든 글꼴 파일.
- `app/layout.tsx`의 서드파티 `<script>`나 `strategy="beforeInteractive"`.
- 몇 줄이면 되는 일에 새 의존성 추가하기.
- 화면이 그 주소로 요청하지 않는 파일을 서비스 워커가 미리 저장하게 두기. `public/images/`와 `public/logo/`의 래스터 이미지는 화면이 `next/image`로 받아서, `app/dev/`나 `app/admin/`만 쓰는 조각은 일반 사용자가 쓰지 않아서 미리 저장에서 뺐습니다(blueprint §7).

### PR 리뷰 체크리스트

- [ ] 새 이미지는 `next/image`와 `sizes`를 쓰고, 크기나 비율 상자가 고정돼 있다.
- [ ] `priority`는 첫 화면 LCP 이미지에만 있다.
- [ ] 새 글꼴 파일이나 외부 글꼴 링크가 없다.
- [ ] 승인 없는 새 서드파티 스크립트가 없다.
- [ ] 의존성을 추가하면 `pnpm next analyze`로 첫 로딩 JS를 확인했다.

## 7. 측정

- 운영 빌드(`pnpm build && pnpm start`)에서 Lighthouse 12.8.2 모바일(simulate)로 3번 재서 가운데 값을 씁니다.
- simulate의 CPU는 측정 PC의 CPU를 4배 느리게 한 값입니다. 점수와 TBT는 PC 상태(전원, 발열, 백그라운드 작업)에 따라 달라지고, 리포트의 `benchmarkIndex`에 나타납니다.
  - 바꾸기 전과 후 빌드를 같은 시간대에 번갈아 잽니다.
  - 결과와 함께 `benchmarkIndex`를 적습니다.
  - 다른 시간대에 잰 결과끼리 비교하지 않습니다.
- 탭 화면의 LCP 요소는 API 응답 뒤에 나타나는 헤더 알림 문구입니다. 그래서 simulate LCP는 그 전에 메인 스레드에서 돈 작업 전체에 가깝고, 요청을 일찍 시작한 효과는 거의 드러나지 않습니다. 실제 스로틀링에서는 요청 시작 시점도 중요합니다. 요약 요청이 하이드레이션을 기다리고 있었고, 하이드레이션 전에 시작하자 장바구니 LCP가 168ms 줄었습니다(6쌍). LCP 변화는 시뮬레이션만이 아니라 실제 스로틀링으로도 잽니다.
- 측정이 좋아진 변경만 남기고 숫자를 커밋 본문에 적습니다. 그렇지 않으면 되돌립니다.
