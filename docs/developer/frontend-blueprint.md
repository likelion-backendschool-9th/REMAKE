# REMAKE 프론트엔드 설계 (Blueprint, 한글 번역)

> [`frontend/blueprint.md`](../../frontend/blueprint.md)의 한글 번역본입니다. AI 에이전트는 영문 원본을 읽고, 개발자는 이 문서를 봅니다. 두 문서는 항상 같은 내용을 유지합니다.

냉장고 속 식재료를 관리하고, AI 맞춤 레시피와 소비기한 알림으로 식재료 낭비를 줄이는 서비스의 프론트엔드 설계 문서입니다.
모바일 우선 PWA로 만들고, PWABuilder(TWA)로 안드로이드 앱으로 패키징합니다.

> §4 라우트는 WBS v2의 프론트 URL 표(2026-11-22, 피그마 기준)를 따릅니다. 기획이나 디자인이 바뀌면 이 문서를 먼저 고친 뒤 코드를 바꿉니다.

## 1. 역할 분담

- **프론트(Next.js)**: 화면과 사용자 상호작용만 담당합니다. 비즈니스 로직과 데이터 저장은 하지 않습니다.
- **백엔드(Spring Boot)**: 인증, 데이터, OCR·AI 처리, 앱 안 알림을 담당합니다.
- 프론트는 Spring REST API만 호출합니다. Next의 Route Handler·Server Action으로 백엔드 기능을 대신 만들지 않습니다.
  예외: 서비스 워커 서빙 라우트(`app/serwist/[path]`).
- **`/api/`는 백엔드 경로입니다.** 운영에서는 프론트와 백엔드가 한 도메인을 같이 쓰고, 프록시가 `/api/`로 시작하는 요청을 경로 그대로 Spring으로 보냅니다. 나머지는 모두 Next.js로 갑니다([`deployment.md`](./deployment.md) 참고).
    - 주소가 `/api/`로 시작하는 라우트(페이지, Route Handler 등)는 만들지 않습니다. 운영에서 그 주소로 온 요청은 Next에 닿지 않습니다. 폴더가 아니라 URL로 판단합니다. 라우트 그룹은 URL에 나타나지 않아서 `app/(group)/api/...`도 주소는 `/api/...`가 됩니다.
    - 나중에 만들 헬스체크(`/healthz`)처럼 프론트 전용 주소는 `/api/` 밖에 둡니다.
- **프론트는 보여 주고, 판단은 백엔드가 합니다.** 계산·검증·권한·한도(레시피 생성 횟수, 소비기한 상태, 식비 집계 등)는 백엔드가 정합니다. 프론트는 받은 값을 보여 주고, 입력 형식(필수·길이)만 검증합니다.
- **서버 컴포넌트가 기본입니다.** 페이지와 레이아웃은 서버 컴포넌트로 둡니다. `"use client"`는 상호작용이나 서버 데이터(TanStack Query, §5)가 필요한 가장 작은 말단 컴포넌트에만 붙입니다.

## 2. 기술 스택

| 영역            | 기술                                                                             | 쓰는 이유                                                                                                                                                                                                                                                                                                                 |
| --------------- | -------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 프레임워크      | Next.js (App Router) + TypeScript                                                | 라우트별 화면 분리, 화면만 담당                                                                                                                                                                                                                                                                                           |
| 패키지 매니저   | pnpm                                                                             | 빠른 설치, lockfile로 7명 의존성 버전 통일                                                                                                                                                                                                                                                                                |
| 스타일          | CSS Modules + CSS 변수                                                           | 별도 라이브러리 없이 컴포넌트 단위 스타일, 디자인 토큰 공유                                                                                                                                                                                                                                                               |
| 서버 데이터     | TanStack Query                                                                   | 서버 데이터 캐싱·다시 불러오기                                                                                                                                                                                                                                                                                            |
| 클라이언트 상태 | Zustand                                                                          | 로그인 정보 등 최소한만                                                                                                                                                                                                                                                                                                   |
| URL 상태        | nuqs                                                                             | 필터·탭·정렬·월 선택을 URL에 저장                                                                                                                                                                                                                                                                                         |
| API 연동        | openapi-typescript + openapi-fetch                                               | Spring OpenAPI에서 타입 자동 생성, 타입 안전한 호출                                                                                                                                                                                                                                                                       |
| 폼              | React Hook Form + Zod                                                            | 온보딩, 커스텀 레시피 입력, 재료 수정 검증                                                                                                                                                                                                                                                                                |
| 날짜            | dayjs                                                                            | 날짜 표시, 식단표 달력                                                                                                                                                                                                                                                                                                    |
| 아이콘          | @solar-icons/react (Solar)                                                       | 트리 셰이킹되는 React 컴포넌트, 오프라인에서도 동작                                                                                                                                                                                                                                                                       |
| 폰트            | Pretendard(`pretendard` 패키지, dynamic subset) + GmarketSans(`next/font/local`) | Pretendard: 한글 UI 폰트, 화면에 나온 글자 묶음만 받음. 거의 모든 화면이 쓰는 묶음은 미리 받음. GmarketSans: 로고 글자와 전체 화면 실패 안내의 영문 제목, 로고 글자만 남긴 파일                                                                                                                                           |
| 스크롤바        | OverlayScrollbars                                                                | 내용 위에 겹쳐 그리는 문서 스크롤바: 자리를 차지하지 않아 시트가 스크롤을 막아도 가운데 화면이 움직이지 않고, 스크롤할 때만 보임. 기본 스크롤바가 겹쳐 그려지는 폰에서는 브라우저 스크롤바를 씀                                                                                                                           |
| 부드러운 스크롤 | Lenis                                                                            | 마우스 휠과 터치 모두 문서 스크롤을 부드럽게 이어 줌(`app/_lib/smooth-scroll.ts`, `syncTouch`). 두 손가락 확대와 확대한 화면 밀기는 기본 동작 그대로, 화면 안 스크롤 상자는 기본 스크롤(`allowNestedScroll`). 화면 전체를 덮는 드로워는 스크롤 상자에 Lenis를 따로 붙임(`OverlayScroll smooth`, `initNestedSmoothScroll`) |
| PWA             | Serwist                                                                          | 서비스 워커, 오프라인 화면. 알림은 앱 안에서만(기기 푸시 없음)                                                                                                                                                                                                                                                            |
| 스토어 배포     | PWABuilder (TWA)                                                                 | 안드로이드 앱 패키지 생성                                                                                                                                                                                                                                                                                                 |
| 웹 배포         | `output: "standalone"` + nginx                                                   | Node 서버를 nginx 뒤에서 실행                                                                                                                                                                                                                                                                                             |
| 코드 품질       | ESLint + Prettier, Husky + lint-staged                                           | 7명 코드 스타일 통일, 커밋 전 자동 검사                                                                                                                                                                                                                                                                                   |
| API 목업        | MSW                                                                              | 백엔드 완성 전 더미 응답으로 화면 개발                                                                                                                                                                                                                                                                                    |

공유 사진 전처리(#329, 사용자 승인 의존성)는 브라우저 Canvas로 축소·압축하며, 브라우저가 HEIC를 직접 읽지 못할 때만 `heic-to/csp`를 동적으로 불러와요. 처리는 기기 안에서 수행합니다. 결과는 최대 5MiB의 JPEG/PNG/WebP이며 원본 HEIC는 전송하지 않아요. 긴 변 2000px·품질 0.8은 구현 시작값으로, 새로운 서버 제한이 아닙니다. 투명도를 유지하고 작은 이미지는 확대하지 않아요. `heic-to`는 LGPL-3.0으로 배포되므로 패키지의 라이선스를 유지합니다.

## 3. 폴더 구조

```
frontend/
├─ app/                  # 라우트. 각 라우트 폴더에 그 라우트만 쓰는 코드를 함께 둔다 (3.1 참고)
│  ├─ layout.tsx         # 루트 레이아웃, globals.css
│  ├─ fonts/             # GmarketSans 파일(woff2) + fonts.ts (next/font/local) + pretendard-css.ts·pretendard-preload.ts(생성 파일) + pretendard-fallback.css
│  ├─ page.tsx           # 스플래시 (/)
│  ├─ public/            # /public/... 라우트 (로그인 전, §4)
│  ├─ user/              # /user/... 라우트 (로그인 후, §4). 예: user/fridge/ingredients/ — 3.1 참고
│  ├─ admin/             # /admin/... 라우트 (운영자, ADMIN만, §4 "어드민 화면")
│  ├─ sw.ts              # 서비스 워커 (캐싱)
│  ├─ serwist/[path]/    # 서비스 워커 서빙 라우트
│  ├─ ~offline/          # 오프라인 대체 화면
│  ├─ dev/               # 화면 컨테이너의 개발 전용 상태 미리보기 (3.1의 7번, 운영에서는 404)
│  ├─ manifest.ts        # PWA 매니페스트
│  ├─ _components/       # @/components: 여러 라우트에서 재사용하는 UI, 도메인을 모름 (Button, BottomSheet ...)
│  ├─ _hooks/            # @/hooks: 여러 라우트가 함께 쓰는 React 훅 (useDebounce 같은 범용 훅, 도메인별 Query 훅 파일 하나)
│  ├─ _api/              # @/api: client.ts(openapi-fetch), schema.d.ts(자동 생성), 여러 라우트가 함께 쓰는 타입·queryKey·요청 함수, 도메인별 파일 하나 (React 없음)
│  ├─ _lib/              # @/lib: 그 밖의 공용 함수
│  │  ├─ events/         # 분석 이벤트 트래커와 화면 코드 상수 (§11 참고)
│  │  ├─ query-client.ts
│  │  ├─ dayjs.ts        # ko 로케일 + 플러그인 설정된 dayjs
│  │  └─ env.ts          # 환경 변수는 여기서만 읽는다
│  ├─ _providers/        # @/providers: 전역 Provider (Serwist, TanStack Query, MSW)
│  └─ _stores/           # @/stores: Zustand 스토어
├─ mocks/                # MSW 핸들러
└─ public/               # 정적 파일, mockServiceWorker.js, (예정) .well-known/assetlinks.json, icons/
```

### 3.1 코로케이션 규칙

코드는 그 코드를 쓰는 페이지나 컴포넌트 옆에 둡니다. 여러 라우트에서 재사용하는 코드만 `app/` 안의 공용 private 폴더(`_components/`, `_hooks/`, `_api/`, `_lib/`)로 올립니다.

```
app/user/fridge/ingredients/
├─ page.tsx                        # 얇게: 화면 컨테이너만 그림
├─ _components/                    # 이 라우트(와 하위 라우트)에서만 쓰는 컴포넌트
│  └─ FridgeContainer/
│     ├─ FridgeContainer.tsx       # JSX만
│     ├─ hook.ts                   # React 훅을 쓰는 로직 (상태, effect, 쿼리, 핸들러)
│     ├─ api.ts                    # 이 컴포넌트만 쓰는 요청 함수 (React 없음)
│     └─ fridgeContainer.module.css
├─ _api/                           # 이 라우트의 컴포넌트 2개 이상이 함께 쓰는 queryKey·요청 함수·변환 함수
├─ _hooks/                         # 이 라우트의 컴포넌트 2개 이상이 함께 쓰는 훅, 파일 하나에 훅 하나 (useUnitRecheck.ts)
├─ _lib/                           # 순수 함수, Zod 스키마, 타입 (React·요청 없음)
└─ [id]/
   └─ edit/
      └─ page.tsx
```

1. **private 폴더.** `_`로 시작하는 폴더는 Next.js private 폴더라서 라우트가 되지 않습니다. 라우트의 화면 외 코드는 모두 `_components/`, `_hooks/`, `_api/`, `_lib/`에 둡니다. 이 안에 `page.tsx`나 `route.ts`를 두지 않습니다.
2. **라우트 단위 고립.** 라우트는 자기 폴더와 상위 라우트 폴더의 코로케이션 코드만 import할 수 있습니다 (예: `app/user/fridge/ingredients/[id]/edit`는 `app/user/fridge/ingredients/_components`를 쓸 수 있음). 형제 라우트나 관련 없는 라우트의 코드는 import하지 않습니다. `app/dev/`(7번 규칙) 말고 예외가 하나 더 있습니다(2026-12-05 사용자 결정): 소셜 로그인에서 돌아오는 화면(`app/public/auth/callback/[provider]`)은 `app/user/fridge/ingredients/_components`의 `FridgeContainer`를 가져와 `loadingOnly`(API를 부르지 않음)로 그립니다. 로그인 API 1을 기다리는 동안의 모습이 곧 도착할 냉장고 스켈레톤과 똑같아 보이게 하기 위해서입니다. 스켈레톤은 냉장고로 갈 것 같을 때만 보입니다: 이 기기에서 온보딩을 마친 계정이 로그인한 적이 있고(`app/_lib/auth/onboarded-login.ts`) `?next=`가 없을 때입니다. 그 밖(처음 로그인, 온보딩, `?next=`로 돌아감, 네이버 재인증 계정 삭제)에는 가운데 스피너를 보입니다. 다른 라우트 간 import는 묻지 않고 더하지 않습니다.
3. **컴포넌트 단위 고립.** 컴포넌트마다 폴더 하나를 둡니다. 다른 컴포넌트의 CSS Module이나 내부 파일(`hook.ts`, `api.ts`)을 import하지 않습니다.
    - `<이름>.tsx`: JSX만 둡니다. props 타입은 훅의 옵션 타입에 JSX만 쓰는 props를 더한 것입니다: `type Props = <이름>Options & { className?: string }`, `function <이름>({ className, ...options }: Props)`.
    - `hook.ts`: React 훅을 쓰는 로직(상태, effect, ref, 쿼리·뮤테이션, 폼 설정, 이벤트 핸들러)을 둡니다. `use<이름>(options)`와 `<이름>Options` 타입을 export하고, props 설명 주석은 이 타입에 답니다. 이 컴포넌트만 쓰는 훅은 같은 파일 안에 export하지 않고 둡니다. 불러오기 실패는 값(`loadError`, `failed`)으로, 동작은 함수(`retry`)로 돌려줍니다.
    - `api.ts`: 이 컴포넌트만 쓰는 요청 함수, queryKey, 응답 변환 함수를 둡니다. React를 import하지 않습니다.
    - `<이름>.module.css`: CSS Module입니다. 컴포넌트 이름에서 첫 글자만 소문자로 씁니다(`fridgeContainer.module.css`).
    - `hook.ts`와 `api.ts`는 넣을 코드가 있을 때만 만듭니다. 쓰는 쪽이 import하는 타입은 `.tsx`에 남겨도 되고, `hook.ts`는 그 타입을 `import type`으로 가져옵니다.
    - `.tsx`에 남겨도 되는 것: `useId`, 단순한 열림·닫힘 `useState`, 애니메이션만을 위한 상태, 공용 훅 한 번 호출(`useRouter`, `useScreen`), 다이얼로그 레이어 연결(`useRef` + `useIsClient` + `useDialogLayer`). 커스텀 훅을 `.tsx` 안에 정의하지 않습니다.
    - 훅이 돌려준 ref는 같은 문장에서 구조 분해로 꺼냅니다(`const { listRef, selectedIndex } = useWheelColumn(column)`). 결과를 객체 하나로 받아 `result.listRef`로 읽으면 `react-hooks/refs`가 렌더 중 ref 접근으로 봅니다.
4. **공유되면 올리기.** 한 라우트(와 하위 라우트) 안에서 컴포넌트 2개 이상이 쓰는 코드는 그 라우트의 private 폴더로 올립니다: queryKey·요청 함수·변환 함수 → `_api/<도메인>.ts`, 훅 → `_hooks/use<이름>.ts`(파일 하나에 훅 하나), 순수 함수 → `_lib/`. 관련 없는 두 라우트가 같은 코드를 필요로 하면 `app/` 안의 공용 폴더로 올립니다: UI 컴포넌트 → `app/_components/<이름>/`, 타입·queryKey·요청 함수 → `app/_api/<도메인>.ts`(React 없음), Query·Mutation 훅 → `app/_hooks/<도메인>.ts`, 범용 React 훅 → `app/_hooks/use<이름>.ts`, 그 밖의 함수 → `app/_lib/`. 공용 코드는 특정 페이지를 알면 안 됩니다.
5. **import 경로.** 코로케이션 코드는 상대 경로(`./hook`, `../_lib/...`)로, 공용 코드는 별칭 `@/components/*`, `@/hooks/*`, `@/api/*`, `@/lib/*`, `@/providers/*`, `@/stores/*`(예: `@/components/Button/Button`)로 import합니다. `@/app/...`에서는 import하지 않습니다 (ESLint로 막음).
6. **화면 컨테이너.** 화면마다 최상위 컴포넌트 하나를 `<화면>Container`라는 이름으로 그 라우트의 `_components/`에 둡니다 (예: `LoginContainer`). `page.tsx`는 `metadata`를 내보내고 그 컨테이너만 그립니다. `params`나 `searchParams`는 읽지 않습니다. 읽으면 응답 전체가 요청 시점 렌더(`no-store`)가 되어, 목록에서 누를 때마다 서버 왕복을 기다리고 bfcache에도 들어가지 못합니다. 이 값이 필요한 라우트는 작은 클라이언트 컴포넌트 `<화면>FromRoute`(또는 `FromQuery`)를 `Suspense` 안에 그리고, fallback은 컨테이너의 불러오는 중 모양으로 둡니다. 이 컴포넌트가 `useParams`/`useSearchParams`로 값을 읽어 컨테이너에 넘깁니다(id는 `app/_lib/route-id.ts`의 `parseRouteId`). 한 번 쓰는 키만 서버에서 읽습니다. OAuth 콜백과 결제 완료 콜백(`authKey`)입니다. `...Screen` 이름은 쓰지 않습니다. 손으로 만들기 번거로운 상태(저장된 값, 열린 드로워)는 기본값이 있는 컨테이너 props로 받아서 개발용 미리보기(7번)가 그릴 수 있게 합니다. 실제 라우트는 기본값을 씁니다.
7. **개발용 미리보기(`app/dev/`).** `/dev/p<N>`은 피그마 영역 하나의 상태 목록이고, `/dev/p<N>/<상태>`는 화면 컨테이너에 props를 넘겨 상태 하나를 그립니다. `app/dev/` 아래 모든 페이지는 `env.isDev`가 아니면 `notFound()`를 불러서 운영에서는 404입니다. 2번 규칙에 적은 소셜 로그인 돌아오는 화면 말고는 이 폴더만 2번 규칙의 예외로, 라우트의 컨테이너(와 그 `_lib` 타입·예시 값)를 상대 경로로 import할 수 있습니다. 다른 곳에서 `app/dev/`를 import하지 않습니다. 컨테이너 기본값은 API를 붙이기 전 실제 라우트가 보일 값으로, 빈 값이거나 서버 값이면 불러오는 중 상태입니다. 예시 값(피그마 그대로의 값)은 `app/dev/`에서만 넘기고 컨테이너 기본값으로 쓰지 않습니다. `dev`는 개발 서버에 배포되기 때문입니다. 운영에서는 `generateStaticParams`가 자리표시 값 하나만 돌려줘서(Cache Components에서는 빈 배열이 빌드 오류) 미리보기 경로를 만들지 않습니다.

공용 컴포넌트 구성:

```
app/_components/Button/
├─ Button.tsx
└─ button.module.css
```

### 3.2 네이밍

위 폴더 구조가 우선입니다. 컴포넌트 폴더와 `.tsx` 파일은 PascalCase, 컴포넌트 자신의 훅·요청은 `hook.ts`·`api.ts`에 두고, 그 밖의 훅 파일은 훅 이름 그대로 씁니다.

| 대상                                     | 규칙                                 | 예                                  |
| ---------------------------------------- | ------------------------------------ | ----------------------------------- |
| 컴포넌트 폴더·`.tsx` 파일                | PascalCase                           | `IngredientCard/IngredientCard.tsx` |
| 컴포넌트 CSS Module                      | 컴포넌트 이름, 첫 글자 소문자        | `ingredientCard.module.css`         |
| 컴포넌트 폴더의 훅·요청 파일             | `hook.ts`, `api.ts`                  | `IngredientCard/hook.ts`            |
| `_hooks/`의 훅 파일                      | 훅 이름                              | `useUnitRecheck.ts`                 |
| 그 밖의 파일·폴더, 라우트 폴더           | kebab-case                           | `query-client.ts`, `meal-plan/`     |
| 동적 세그먼트·슬롯                       | camelCase                            | `[userId]`, `@sidePanel`            |
| 컴포넌트·페이지·타입·Context·클래스·enum | PascalCase                           | `UserProfilePage`, `AuthContext`    |
| 함수·변수                                | camelCase                            | `formatDate`                        |
| 훅                                       | `use` + camelCase                    | `useAuth`                           |
| 상수                                     | UPPER_SNAKE_CASE                     | `MAX_RECIPE_PER_DAY`                |
| 약어                                     | 단어 하나로 취급                     | `ApiClient`, `api-client.ts`        |
| 이벤트 핸들러                            | `handle` + 동작, props는 `on` + 동작 | `handleSubmit`, `onSubmit`          |
| boolean                                  | `is` / `has` / `can` 접두사          | `isOpen`, `hasError`                |

## 4. 화면 / 라우트

출처: WBS v2 3장 "프론트 URL"(2026-11-22). 형식은 `/{역할자}/{기능}/{자원}`입니다. 역할자는 `public`(로그인 전), `user`(로그인 후), `admin`(운영자, ADMIN role만. 11/26 추가, 아래 "어드민 화면") 셋입니다. 예외는 스플래시 `/` 하나뿐입니다.

- 시트·모달·드로워·로딩·실패는 따로 주소가 없고, 그 화면 안의 상태입니다. 예외: 이용 약관과 개인정보 처리방침은 공개 페이지입니다. 구글 소셜 로그인 동의 화면에 주소가 필요해서입니다. 결제 약관은 구독 화면 드로워로 둡니다.
- 404·타임아웃 화면(피그마 디자인 페이지)도 따로 주소가 없습니다. 없는 주소와 `notFound()`는 최상위 `app/not-found.tsx`(피그마 404 6543:8903, "냉장고로 돌아가기"는 냉장고로 이동)를 보입니다. 처음 불러오기가 시간 초과로 끝나면 같은 주소에서 최상위 `app/error.tsx`가 타임아웃 화면(피그마 타임 아웃 6543:8918, ←와 "이전 페이지로 이동"은 이전 화면으로, 탭에 이전 기록이 없으면 냉장고로, §5 에러)을 보입니다. 둘 다 `app/_components/FailurePage`(영문 제목·그림·두 줄 안내·아래 버튼)를 쓰고, p3.3의 OCR 실패 상태(피그마 p3.3-요청 실패 6543:8890)도 같은 컴포넌트를 쓰며, 아래 버튼 위에 회색 텍스트 버튼 "갤러리에서 고르기"가 있습니다(앨범을 열고, 고른 사진을 같은 화면에서 다시 분석).
- 로그인하지 않았으면 모든 `/user/...` 라우트에서 `/public/auth/login`으로 보냅니다. 로그인했으면 `/`와 로그인 화면에서 `/user/fridge/ingredients`(인덱스)로 보냅니다.
- 온보딩은 첫 로그인 직후 필수입니다. 건너뛰기 버튼은 없습니다. 가구원 수는 입력해야 넘어가고, 알레르기는 0개여도 됩니다.
- 사용 가이드(코치 마크, 피그마 "추가 화면" > 코치 마크, WBS 라우트 목록에는 없음): 온보딩을 마친 직후(API 4 성공) 냉장고 위에 한 번 뜹니다. 따로 라우트를 두지 않습니다. `AllergiesContainer`가 메모리 신호(`app/_lib/coach-mark.ts`)를 켜고, `app/user/layout.tsx`에 둔 `app/user/_components/CoachMarkHost`가 냉장고(`HOME_PATH`)에 도착하면 `CoachMark`를 엽니다. 닫으면 신호를 지웁니다. 브라우저 저장소에는 남기지 않으므로, 가이드를 보던 중 새로고침하거나 앱을 다시 열면 다시 나오지 않습니다. 순서는 시작 → 냉장고 → 영수증 → 레시피입니다. 좌우로 밀어 넘기고(마우스로 끌기, ← → 키도 됨), 시작 화면은 4초 뒤 냉장고 화면으로 저절로 넘어갑니다(처음 한 번만). 시작 화면의 커서는 2초마다 왼쪽으로 미끄러집니다. 냉장고·영수증·레시피 화면은 보일 때마다 번호 안내가 번호 순서대로 아래에서 올라오고, 1.8초 안에 모두 올라옵니다. 오른쪽 위 X·뒤로 가기·Esc로 닫습니다. 맨 위 스텝 바(피그마 "스탭 바")는 냉장고·영수증·레시피 3칸입니다(시작 화면은 칸이 없어 그 화면에서는 모두 비어 있음. 피그마 프레임은 4칸이지만 팀에서 3칸으로 정함). 지금 화면까지의 칸을 채웁니다. 그 화면에 오면 칸이 왼쪽에서 오른쪽으로 차오르고, 앞 화면으로 돌아가면 다시 비워집니다. 딤 아래 앱 화면은 피그마 코치 마크 프레임이 아니라 dev의 실제 냉장고·영수증·레시피 화면을 따릅니다. `CoachMarkScenes`가 실제 `MainHeader`와 `FridgeContainer`·`ReceiptsContainer`·`RecipesContainer`와 같은 레이아웃 값으로 그립니다(데이터는 보여 주기용). 이 화면들의 레이아웃을 바꾸면 `CoachMarkScenes`도 함께 맞춥니다. 번호 묶음(강조 영역 + 연결선 + 안내)은 피그마 프레임의 상대 배치를 유지한 채, 그 화면에서 대상이 있는 자리(`data-coach-anchor`, 가이드가 열리거나 크기가 바뀔 때 잼)로 위아래로 옮겨 붙습니다. 실제 화면처럼 반응형입니다(폭 최대 480, 크기는 그대로). 폭이 있는 강조 영역은 좌우 16을 두고 늘어나고, 오른쪽에 있는 부분(더하기 버튼·빠른 이동 버튼·닫기)은 오른쪽에 붙습니다. 화면 높이가 770보다 낮을 때만 가이드 전체를 줄입니다. 빠른 이동 버튼은 아직 실제 냉장고에 없어 화면 아래 끝 기준으로 둡니다. 연결선은 피그마 SVG(`public/images/coach-mark/`)입니다. 미리보기: `/dev/p1/coach-mark`.

| 라우트                                       | 화면(피그마)                      | 비고                                                                                                     |
| -------------------------------------------- | --------------------------------- | -------------------------------------------------------------------------------------------------------- |
| `/`                                          | 스플래시                          | 로그인 여부를 보고 로그인 또는 냉장고로                                                                  |
| `/public/auth/login`                         | p1 로그인                         | 카카오·네이버·구글, "최근 로그인" 말풍선, 이용 약관·개인정보 처리방침 링크                               |
| `/public/legal/terms-of-service`             | 이용 약관                         | 로그인 없이 여는 공개 페이지. 구글 로그인 동의 화면에 넣는 주소                                          |
| `/public/legal/privacy-policy`               | 개인정보 처리방침                 | 로그인 없이 여는 공개 페이지. 구글 로그인 동의 화면에 넣는 주소                                          |
| `/public/about/team`                         | About us (WBS 밖)                 | 로그인 없이 여는 공개 페이지. 프로젝트 소개, 팀원 카드, 저장소 링크                                      |
| `/public/auth/callback/[provider]`           | (화면 없음)                       | 소셜 인증 되돌아오는 주소. API 1(로그인) 또는 API 10(네이버 재인증) 호출. 기다리는 화면: §3.1 2번        |
| `/user/onboarding/household`                 | p1.1 가구원 수                    | 1~50, 숫자만. 입력 전 "다음" 비활성. 온보딩을 마친 회원은 냉장고로(#443)                                 |
| `/user/onboarding/allergies`                 | p1.2 알레르기 선택                | 칩 19개, 0개 가능. 온보딩 값 두 개를 한 번에 저장(API 4). 온보딩을 마친 회원은 냉장고로(#443)            |
| `/user/setting/profile`                      | p1.3 계정(예전 설정)              | 레시피 수, 나의 레시피 행. 알림 받기 없음(12/8). 모달·사이트맵 드로워 안                                 |
| `/user/setting/household`                    | p1.3.1 가구원 설정                |                                                                                                          |
| `/user/setting/excluded-ingredients`         | p1.3.2 알레르기 재료 제외         | 0개 가능                                                                                                 |
| `/user/setting/subscription`                 | p1.3.4 구독 관리(구독 전·구독 중) | 토스페이먼츠 카드 등록                                                                                   |
| `/user/setting/subscription/billing-success` | (화면 없음)                       | 토스가 돌려보내는 주소. 구독 시작(API 59) 후 구독 관리로                                                 |
| `/user/setting/subscription/billing-fail`    | (화면 없음)                       | 토스 실패·취소 때 돌아오는 주소. 토스트 후 구독 관리로                                                   |
| `/user/setting/account-deletion`             | p1.3.3 이메일 인증번호            | 카카오·구글만. 네이버는 재인증                                                                           |
| `/user/recipe/my-recipes`                    | p1.3.6 나의 레시피                | 탭 전체·공유·즐겨찾기(`?tab=`), 정렬 시트(`?sort=`). `/user/recipe` 아래                                 |
| `/user/fridge/ingredients`                   | p2 냉장고(인덱스)                 | 상태 카드, 위치·종류 시트, 재료 담기·사용 여부 시트                                                      |
| `/user/fridge/ingredients/new`               | p2.2 재료 추가                    |                                                                                                          |
| `/user/fridge/ingredients/[id]/edit`         | p2.1 재료 수정                    | 값 변경 시트, 삭제 아이콘                                                                                |
| `/user/receipt/receipts`                     | p3 영수증                         | 월 선택, 주차 묶음                                                                                       |
| `/user/receipt/receipts/[id]`                | p3.2 영수증 상세                  | 삭제 모달이 이 화면 안                                                                                   |
| `/user/receipt/scan`                         | p3.1 카메라·이미지 업로드         | 파일 입력으로 기본 카메라 앱, 앱 안 카메라 없음(domain-rules 3)                                          |
| `/user/receipt/scan/result`                  | p3.3 OCR 결과                     | 기다리는 동안 스켈레톤. OCR 실패는 이 주소 안의 상태(피그마 p3.3-요청 실패, 오류 `code`마다 문구가 다름) |
| `/user/receipt/scan/items/new`               | p3.3.2 OCR 재료 추가              |                                                                                                          |
| `/user/receipt/scan/items/[index]/edit`      | p3.3.1 OCR 재료 수정              | 고친 값은 등록할 때까지 화면 상태로만 둠                                                                 |
| `/user/receipt/patterns`                     | p3.4 나의 소비                    |                                                                                                          |
| `/user/receipt/patterns/discarded`           | p3.4.1 이번 달 버린 식재료        | p3.4 "N월 버린 식비"를 누르면 들어옴. `?month=2026-11`                                                   |
| `/user/recipe/saved-recipes`                 | p4.1 레시피(메인)                 | 금주 TOP 3, 저장 목록, 빠른 생성 모달·횟수 소진 스낵바가 이 화면 안                                      |
| `/user/recipe/custom`                        | p4.1.2 커스텀 레시피              | 선택식만, 자유 입력 없음                                                                                 |
| `/user/recipe/results/[id]`                  | p4.1.3 생성 결과                  | 로딩·실패·횟수 소진은 이 주소 안의 상태                                                                  |
| `/user/recipe/recipes/[id]`                  | p4.1.1 레시피 상세                |                                                                                                          |
| `/user/recipe/recipes/[id]/cook`             | p4.1.1.2 요리 완료 재료 차감      |                                                                                                          |
| `/user/recipe/shared-recipes`                | p4.1.4 금주의 인기 레시피         | 랭킹, 검색                                                                                               |
| `/user/recipe/shared-recipes/new`            | p4.1.1.1 레시피 공유 작성         |                                                                                                          |
| `/user/recipe/shared-recipes/[id]`           | p4.1.4.1 공유 레시피 상세         | 신고 시트. 작성자(`canDelete`)는 p4.1.4.2 메뉴(삭제·수정), 저장 바 없음                                  |
| `/user/recipe/shared-recipes/[id]/edit`      | p4.1.4.2.1 내 공유 레시피 수정    | 제목·사진만. 작성자 삭제·수정 API 연동(#299)                                                             |
| `/user/meal-plan/calendar`                   | p5 식단표                         | 빈 화면, 월 달력, 날짜 시트, ⋮ 시트(삭제·교체), 횟수 소진 스낵바                                         |
| `/user/meal-plan/meal-plans/new`             | p5 식단표 생성 설정               | 겹침 모달이 이 화면 안. 횟수 0이면 버튼 꺼짐(소진은 p5에서 알림). 비동기(§5)                             |
| `/user/notification/notifications`           | p6 알림                           |                                                                                                          |
| `/user/cart/cart-items`                      | p7 장바구니                       | 삭제 모드, 레시피 리스트 펼치기("냉장고 추가", #559). 수량 시트 없음(#513)                               |

아직 위치가 정해지지 않은 화면(화면 대기): 이번 달 버린 식재료 금액, 레시피 추천 여부.

### 어드민 화면(11/26 운영자 페이지)

출처: 피그마 '운영자 페이지'(노드 2005:4)와 11/26 기획 WBS. 데스크톱 1440. 어드민 프론트 기능 이름은 사이드 메뉴 묶음 `monitoring`·`operation`입니다.

- 모달·토스트·빈 화면·오류는 그 화면 안 상태입니다. a3 탭은 주소에 넣어 대시보드 이상 징후 "기능별 지표 보기"에서 바로 열 수 있게 했습니다.
- 모든 `/admin/...` 라우트는 공통 레이아웃(사이드 메뉴·처리 대기 신고 숫자(API 65)·운영자 계정·"서비스로 돌아가기"(`/`로))을 씁니다.
- 프론트는 `GET /user/profile`(API 5)의 `role`로 먼저 판단하고, ADMIN이 아니면 서버가 403 `FORBIDDEN`을 줍니다. 어느 쪽이든 a0 권한 없음 화면을 보여 줍니다. a0 로딩·불러오기 실패는 각 어드민 화면 안 상태입니다.

| 라우트                                      | 화면(피그마)           | 비고                                                                                   |
| ------------------------------------------- | ---------------------- | -------------------------------------------------------------------------------------- |
| `/admin`                                    | (화면 없음)            | `/admin/monitoring/dashboard`로 이동                                                   |
| `/admin/monitoring/dashboard`               | a1 대시보드            | 이상 징후·데이터 없음이 이 화면 안. API 61                                             |
| `/admin/monitoring/funnels`                 | a2 퍼널                | API 62                                                                                 |
| `/admin/monitoring/metrics/[tab]`           | a3 기능별 지표(탭 8개) | `tab` = registration·consumption·ai·meal-plan-cart·shared·retention·cost·error. API 63 |
| `/admin/monitoring/events`                  | a6 이벤트 로그         | 검색 결과 없음이 이 화면 안. API 64                                                    |
| `/admin/operation/reports`                  | a4 신고 관리           | 처리 대기·처리 완료·빈 화면이 이 화면 안. API 65                                       |
| `/admin/operation/reports/[sharedRecipeId]` | a4.1 신고 상세         | 확인 모달 3개·처리 끝남·토스트·이미 처리됨·4차 안내가 이 화면 안. API 66, 67           |
| `/admin/operation/users`                    | a5 사용자 관리         | 상세 패널·횟수 조정 모달·상태 6개가 이 화면 안. API 68, 69, 70                         |
| `/admin/operation/weekly-rewards`           | a7 랭킹·보상           | 보상 없음·3개 미만이 이 화면 안. API 71                                                |

## 5. 데이터 흐름

```
Spring API ──(OpenAPI 문서)──> pnpm gen:api ──> app/_api/schema.d.ts
                                                     │
화면(page.tsx) ─> <화면>Container ─> hook.ts 또는 @/hooks (useQuery) ─> api.ts, _api/ 또는 @/api ─> app/_api/client.ts ─> Spring API
                                                     │
                              개발 중 NEXT_PUBLIC_API_MOCKING=true ─> MSW 더미 응답
```

- **API 주소**: 운영 이미지는 `NEXT_PUBLIC_API_BASE_URL`을 빈 값으로 빌드합니다. 그래서 `app/_api/client.ts`가 같은 도메인의 상대 경로(`/api/...`)로 호출하고, 프록시가 Spring으로 넘깁니다. 로그인 쿠키도 CORS 설정 없이 동작합니다. 로컬 개발에서는 기본값 `http://localhost:8080`을 씁니다(출처가 달라서 백엔드에 CORS 설정이 필요합니다).
    - 상대 경로는 브라우저에서만 동작합니다. API는 Client Component(TanStack Query)에서 호출합니다. Server Component에서 백엔드를 불러야 하면 먼저 물어봅니다. 실행할 때 넘기는 서버용 주소가 따로 필요합니다.
- **서버 데이터**는 전부 TanStack Query로 관리합니다. Zustand에 서버 데이터를 복사하지 않습니다.
- **OCR과 AI 레시피 생성**은 각각 동기 요청 한 번이고, 응답에 결과가 담깁니다. 기다리는 동안 로딩 화면을 보여 줍니다(시간 제한: OCR 30초, AI 레시피 60초). 작업 ID, polling, 스트리밍은 없습니다.
- **식단표 생성**은 비동기입니다. API 38이 202로 바로 응답하면 냉장고(인덱스) 화면으로 이동해 토스트 "식단을 완성하면 알림을 보내 드려요"를 띄우고, 결과는 앱 안 알림과(감시 중이면) 짧은 결과 토스트로 옵니다. 생성 중 화면은 없습니다. `/user`에서 띄울 토스트는 `showFlashToast(문구)`(`app/_lib/flash-toast.ts`)로 남기면 `app/user/layout.tsx`의 `FlashToastHost`가 띄웁니다(`router.push` 직후뿐 아니라 `MealPlanWatchHost`가 API 43의 `latestType`/`latestMealPlanId`로 완성·실패를 감지했을 때도). Flash 토스트는 화면 안 토스트보다 한 단 위에 쌓여 겹치지 않습니다. 로그아웃·로그인 풀림 때는 `stopMealPlanWatch`로 감시를 지웁니다.
- **queryKey**는 요청 함수와 같은 곳에 둡니다. 컴포넌트의 `api.ts`, 라우트의 컴포넌트 여러 개가 함께 쓰면 그 라우트의 `_api/<도메인>.ts`, 여러 라우트가 함께 쓰면 `app/_api/<도메인>.ts`. 예: `fridgeKeys.all`, `fridgeKeys.detail(id)`
- 사용자가 입력해서 요청에 들어가는 글(검색어, `?q=`)은 `useDebounce`(`app/_hooks/useDebounce.ts`, 기본 300ms)를 거친 뒤 queryKey에 넣습니다. 글자를 칠 때마다 요청이 나가지 않게 하려는 것입니다. 입력을 비웠을 때는 기다리지 않고 바로 전체 목록을 보여 줘도 됩니다.
- **API 클라이언트**: 모든 호출은 `app/_api/client.ts`를 거칩니다. 쿠키를 함께 보냅니다(`credentials: "include"`). 타임아웃은 `AbortSignal.timeout`으로 겁니다. 개발 중에는 넉넉하게 기본 30초, OCR 60초, AI 레시피 생성 120초로 둡니다. 프론트 타임아웃은 백엔드 제한(위 참고)보다 길어야 합니다. 그래야 프론트가 먼저 끊지 않고 서버의 `OCR_TIMEOUT`·`AI_TIMEOUT` 응답을 화면에서 처리할 수 있습니다. 최종 값은 개발 막바지에 #122에서 정합니다.
- **재시도**: GET만 1회 재시도합니다. POST·PUT·PATCH·DELETE는 재시도하지 않습니다. TanStack Query는 기본으로 3회 재시도하므로 query는 1, mutation은 0으로 설정합니다.
- **캐싱**: 서버 데이터는 브라우저에서 받으므로 Next fetch 캐시(`force-cache`, `revalidate`, `revalidateTag`)는 적용되지 않습니다. `staleTime`은 숫자 대신 `app/_api/cache-policy.ts`의 `STALE_TIME` 단계로 정합니다.
    - `static`(10분): 거의 안 바뀌는 공용 데이터.
    - `periodic`(5분): 정해진 주기로 바뀌는 공용 데이터.
    - `realtime`(0): 열 때마다 최신이어야 하는 개인 데이터. 한 화면의 두 곳이 같이 읽으면 `short`(30초).
    - `default`(60초): 검색·필터 목록을 포함한 나머지 전부.
    - 변경 요청은 모두 영향받는 키에 `invalidateQueries`를 합니다. 자세한 내용: [frontend-performance](./frontend-performance.md) §3.
- **페이지 목록(무한 스크롤)**: `?page=&size=`에 `{ content, page, hasNext }`로 답하는 API(저장 레시피, 알림, 어드민 목록)는 `useInfiniteQuery`에 `app/_api/paging.ts`의 `initialPageParam: FIRST_PAGE`, `getNextPageParam`, `PAGE_SIZE`를 넣고, `select`에서 `flattenPages`로 페이지를 이어 붙이며(페이지 사이에 같은 id가 다시 오면 처음 것만 남김), 첫 페이지를 받은 뒤 목록 아래에 `<LoadMore query={query} />`(`app/_components/LoadMore`)를 둡니다. `LoadMore`는 목록 끝이 화면에서 200px 안으로 들어오면 다음 페이지를 받고(`app/_hooks/useInfiniteScroll.ts`, IntersectionObserver), 받는 동안 공용 `Spinner`(`app/_components/Spinner`, 24px)를 살짝 튀어 오르듯 보이며, 다음 페이지가 실패하면 문구와 "다시 불러오기"를 보이고(자동으로 되풀이하지 않음), 마지막 페이지면 아무것도 그리지 않습니다. Lenis가 터치 스크롤을 맡아서(`app/_lib/smooth-scroll`, `syncTouch`) 브라우저 기본 바운스가 나오지 않으므로, 다음 페이지가 남아 있을 때 터치 화면에서 목록 끝을 넘어 더 당기면 화면 내용(`main`)이 고무줄처럼 저항을 받으며 올라오고 스피너가 커지며 나타납니다. 손을 떼면 튕기며 돌아오고, 충분히 당겼으면 다음 페이지를 받습니다(`app/_components/LoadMore/hook.ts`. 움직임 줄이기 설정이면 없고, 마우스 휠에는 효과가 없음). 문서가 실제로 스크롤될 때만 당깁니다(`document.documentElement.scrollHeight > window.innerHeight`). 어드민 목록은 `OverlayScroll` 안에서 스크롤되어 창이 움직이지 않으므로 당기기를 하지 않습니다. 이미 다 받은 목록을 나눠 그리는 경우(예: 버린 식재료, #561: 50줄씩)는 쿼리 모양의 값을 `LoadMore`에 넘기고, 줄을 더 붙이기 전에 스피너를 0.4초 보입니다. 이후 받기가 실패해도 이미 보인 페이지는 그대로 두고, 화면 전체 오류는 캐시 데이터가 없을 때만 보입니다(`isError && data === undefined`). 다시 열 때마다 0페이지부터 받으려는 목록(예: 알림, `staleTime: 0`)은 `gcTime: 0`으로 두어 화면이 없어지면 캐시를 바로 지우고, 다시 열 때 첫 페이지만 받게 합니다(`resetQueries`를 unmount cleanup에서 부르면 관찰자가 남은 채로 첫 페이지를 다시 받으니 쓰지 않습니다). 예: `app/user/notification/notifications`.
- **에러**: 백엔드 에러 `code`를 사용자 문구로 바꾸는 표는 `app/_lib/error-messages.ts` 하나로 관리합니다(§10 에러). 처음 불러오기가 `CLIENT_TIMEOUT`(1번 다시 보낸 뒤에도, 프록시 504 포함)으로 끝난 조회는 최상위 `app/error.tsx`로 던져져(`app/_lib/query-client.ts`의 `throwOnError`) 타임아웃 화면을 보입니다. 이미 받은 값이 있는 조회는 그 값을 그대로 보입니다. 타임아웃 화면이 뜨면 `app/error.tsx`가 `useQueryErrorResetBoundary().reset()`을 부릅니다. 그러지 않으면 TanStack Query가 던진 조회를 다시 마운트돼도 부르지 않고(`retryOnMount=false`) 다시 던져서, 이전 화면으로 갔다가 그 조회를 쓰는 화면(예: `/user` 레이아웃의 알림 요약)에 다시 들어오면 요청 없이 타임아웃 화면이 다시 뜹니다. 변경 요청은 화면마다 따로 안내합니다(OCR·레시피 생성은 각자의 실패 화면).
- **낙관적 업데이트**: 한 번 눌러 결과를 미리 알 수 있는 토글(저장, 즐겨찾기, 하트, 읽음)과 사용자가 고른 행의 삭제(장바구니 선택 삭제, 식단 칸 삭제)는 `onMutate`에서 (`cancelQueries` 뒤) 캐시를 바꾸고, `onError`에서 바꾼 항목만 되돌리고, `onSuccess`에서 서버 값을 반영한 뒤 무효화합니다. 서버가 정하는 결과, 확인을 묻는 삭제, 화면을 떠나는 동작에는 쓰지 않습니다. Server Actions나 `useOptimistic`은 쓰지 않습니다. 자세한 내용: [frontend-performance](./frontend-performance.md) §2.
- **중복 제출과 호출 제한**(#444): POST·PUT·PATCH·DELETE를 보내는 버튼(저장·삭제·결제·생성·신고)은 요청이 끝날 때까지 누르지 못하게 합니다. `Button`에 `isLoading` 또는 `disabled={mutation.isPending}`을 넘기고(`isLoading`도 버튼을 막습니다), 한 번 누르면 여러 단계가 이어지는 경우는 ref로 핸들러를 막습니다. 아직 API를 붙이지 않은 화면은 붙일 때 같이 넣습니다. 서버도 1분 호출 수를 제한하고(공개 API IP당 20회, 로그인 API 회원당 120회, AI·OCR API 회원당 5회, 이벤트 전송 회원당 30회는 이벤트 트래커가 처리. `backend/src/main/resources/application.yml`의 `remake.rate-limit`), 넘으면 `429 RATE_LIMITED`와 `Retry-After`(초)를 돌려줍니다. 다른 에러처럼 `getErrorMessage`로 보여 주고("잠시 후 다시 시도해 주세요"), 자동으로 다시 보내지 않습니다.
- **로그인 풀림·인증 실패 처리** (상태 코드가 아니라 `code`로 판단합니다. [`errors.md`](../agent/spec/errors.md), 영문):
    - `TOKEN_EXPIRED`(쿠키 안의 액세스 토큰이 30분이 지나 만료. 액세스 쿠키 자체는 리프레시 쿠키와 같은 14일 동안 남아 있어서, 만료된 요청이 `UNAUTHORIZED`가 아니라 이 경로로 옵니다. #691): `POST /api/v1/public/auth/refresh`(API 2)를 한 번 부르고, 원래 요청을 한 번 다시 보냅니다. 사용자에게는 아무것도 보여 주지 않습니다. 여러 요청이 함께 만료되면 재발급은 한 번만 하고 나머지는 그 결과를 기다립니다.
    - `REFRESH_TOKEN_INVALID`(재발급 실패: 14일이 지났거나 지워졌거나 위조된 리프레시 토큰)와 `UNAUTHORIZED`(액세스 쿠키가 없거나 위조됨): TanStack Query 캐시를 비우고 `/public/auth/login`으로 보낸 뒤, 로그인하면 원래 주소로 돌아갑니다. 이 처리는 `app/_lib/auth/login-redirect.ts`가 하고 `app/_providers/app-providers.tsx`에서 등록합니다. 원래 주소는 `?next=`에 담고, `/user`·`/admin` 경로일 때만 따릅니다. `/user`·`/admin` 화면에서만 보냅니다. 스플래시(`/`)는 API 5로 직접 확인해 로그인·온보딩·냉장고로 이동합니다.
    - `ACCOUNT_SUSPENDED`(보호 API·refresh·스플래시 프로필의 403, `AccountBanFilter` 등, #548): TanStack Query 캐시를 비우고, 로그아웃 이벤트 없이 쿠키·API 응답 캐시만 지우며(`app/_lib/auth/logout.ts`의 `clearSessionBestEffort`, `reportAuthFailure: false`로 정지 처리가 다시 돌지 않게 함), **`?next=` 없이** `/public/auth/login?suspended=1`로 보냅니다. 정지 중에는 보호 화면으로 돌아가도 막히기 때문입니다. 로그인 화면은 정지 안내 토스트를 한 번 띄운 뒤 주소에서 `suspended`를 뺍니다. `/user`·`/admin`만 공용 리다이렉트를 쓰고, 스플래시(`/`)는 프로필 호출에서 `reportAuthFailure`를 끄고 직접 처리해 이동이 겹치지 않게 합니다. `SHARE_SUSPENDED`·`FORBIDDEN`은 로그인 풀림으로 보지 않습니다.
    - 이 처리는 `app/_api/client.ts`(`createApiFetch` / `setAuthFailureHandler`) 한 곳에서 합니다. 화면에서는 이 코드들을 다루지 않습니다.
- **Zustand**에는 진짜 전역 상태(로그인 사용자 요약, UI 설정)와, props로 내리면 3단계를 넘는 상태만 둡니다.
- **URL 상태**: 필터·탭·정렬·월 선택은 nuqs로 URL에 둡니다. 바텀시트·모달·드로어는 URL에 넣지 않고 로컬 상태로 관리합니다(뒤로가기: §7.1).
- **환경 변수**: 브라우저에 노출해도 되는 값만 `NEXT_PUBLIC_`을 붙입니다. 비밀 값은 서버에서만 씁니다.

- **공유 랭킹(#398)**: `useInfiniteQuery`의 첫 페이지는 빈 cursor, 이후는 서버의 nextCursor로 조회합니다. 인기순은 첫 검색의 TOP 100 순서·순위·주차를 PostgreSQL에 24시간 고정하되 매 페이지의 공개 상태·내용은 현재 값을 확인하고, 최신순은 공유 시각·ID 뒤에서 이어 받습니다. 10개씩 기본(자동, 무한 스크롤) LoadMore와 flattenPages로 받습니다(2026-12-15 사용자 결정, 수동 버튼을 대체). 비활성 랭킹 페이지는 상세 복귀와 레시피 홈에서 재진입할 때 모두 QueryClient 기본 메모리 보관 시간인 5분 동안 유지합니다(#742, 2026-12-09 사용자 결정). 같은 검색·정렬 조건의 캐시가 남아 있으면 불러온 페이지를 재사용하고, 캐시가 정리되거나 새로고침하면 첫 페이지부터 시작합니다. 상세 복귀에서는 Next의 스크롤 복원을 지원하며, 홈에서 재진입할 때 같은 스크롤 위치까지 보장하지는 않습니다. `staleTime: 0`, 일반 재조회, 접근 불가로 확인된 글 제거는 유지하고 검색·정렬 조건별 쿼리 키는 구분합니다. 다음 cursor가 INVALID_INPUT으로 거부되면 기존 행을 유지하고 “처음부터 불러오기”를 제공하며, 누르면 해당 쿼리를 초기화하고 새 첫 페이지를 받습니다. 독립 배포 중 nextCursor가 없는 구 BE에 한해서만 기존 offset으로 이어 받습니다. 전체 계약은 [공유·장바구니 가이드](guide/07_shared-cart.md)의 공유 규칙을 따릅니다. **주 전환(#730)**: TOP 3·랭킹 쿼리 키에는 현재 KST 주(`useKstWeek`, 월요일 날짜)를 넣습니다. 한국 시간 월요일 00시가 지나거나 화면 복귀(visibilitychange/focus/pageshow/online) 때 주가 바뀌면 키가 바뀌고, 이전 주 TOP 3·랭킹 쿼리는 취소·삭제되어 늦게 도착한 이전 주 응답이나 기존 페이지·nextCursor가 새 주 목록에 섞이지 않습니다. 서버가 아직 이전 주 `weekStart`를 돌려주면(기기 시계가 빠른 경우) 그 쿼리 키를 30초 뒤 한 번 다시 받고(정렬·검색·주 키별로 세며, 타이머가 실제로 돈 뒤에만 완료로 적어 검색·정렬 변경으로 취소되면 다시 예약), 주차 필드가 없는 TOP 3는 화면을 연 채 주가 바뀌면 30초 뒤 한 번 다시 받습니다. `rankChange`는 같은 주 최근 KST 정각 기준 순위 - 현재 순위(#729)이며 인기순 cursor 페이지 동안 고정됩니다. 첫 페이지의 `weekStart`·`rankingAt`·`rankBaselineAt`을 보존합니다. 랭킹 화면이 보이는 동안에는 10분마다 다시 조회합니다(`refetchInterval`, 백그라운드에서는 멈춤, 2026-12-09 사용자 결정). 무한 쿼리 재조회는 빈 cursor로 새 첫 조회를 하고 새 nextCursor로 펼쳐 둔 페이지 수만큼 다시 받으므로 목록 길이는 유지되고 이전 행·커서와 섞이지 않습니다. TOP 3는 주기 조회 없이 5분 staleTime을 유지합니다.

## 6. 스타일 규칙

- Tailwind나 CSS-in-JS 라이브러리를 쓰지 않습니다. **CSS Modules(`*.module.css`) + `globals.css`의 CSS 변수**만 씁니다.
- 아이콘은 `@solar-icons/react`의 스타일별 경로에서 import합니다. 예: `import { HomeIcon } from "@solar-icons/react/linear"`. 기본 크기·색·선 두께는 `globals.css`의 `--solar-*` 변수로 정합니다.
- 디자인 토큰은 [`design-tokens.md`](./design-tokens.md)를 따릅니다. 피그마 디자인 시스템(`0. 기초`)의 변수·스타일을 이름 그대로 옮긴 것이고, CSS 변수 이름은 피그마 Dev Mode의 코드 이름과 같습니다(`var(--color-text-strong)`, `var(--space-16)`, `font: var(--font-content)`). `design/tokens/build_tokens.py`가 만들고, 결과를 `app/tokens.css`로 복사해 `globals.css`에서 불러옵니다. `app/tokens.css`는 손으로 고치지 않습니다. 피그마에서 변수·스타일이 걸린 값은 같은 이름의 토큰을, 걸리지 않은 값은 프레임 값을 그대로 씁니다.
- 모바일 우선입니다. 기준 폭은 360px입니다. 기본 레이아웃 최대 폭은 `--layout-max-width`(480px), 좌우 여백은 `--layout-gutter`입니다. 480px보다 넓은 화면은 480px 컨테이너를 가운데 정렬해 보여 줍니다. 최상위 `app/layout.tsx`가 모든 화면을 컨테이너 하나(`app/layout.module.css`)로 감싸므로 화면마다 최대 폭을 걸지 않습니다. 운영자 화면(`/admin/...`)은 데스크톱 화면이라 이 컨테이너 폭을 바꾸지 않고 운영자 레이아웃이 `position: fixed`로 화면 전체를 덮습니다. 그래서 다른 화면은 480px 폭을 그대로 씁니다. 컨테이너 배경은 `bg/surface`이고 그림자(`0 4px 8px`, 검정 25%)가 있으며, 그 바깥은 `#DAE1EC`(`body`의 `--layout-outside-bg`, 피그마 `qr` 6594:8937)입니다. 화면이 폭 1200px·높이 600px 이상이면 `app/_components/DesktopQrPanel`(최상위 레이아웃에서 컨테이너보다 앞에 그림)이 컨테이너 왼쪽 아래에 "휴대폰으로 열기" 안내를 보입니다(피그마 추가 화면 `QR-모바일에서 열기` 6591:1042: 로고 마크, 문구, 피그마 `qr` 6589:7034를 내보낸 `public/images/desktop/remake-qr.svg`). 컨테이너 가장자리와 20px 겹치므로 클릭을 받지 않고(`pointer-events: none`), 더 좁은 화면에서는 그리지 않습니다. 컨테이너는 `overflow: clip`이라 그림자처럼 넘치는 것이 바깥에 보이지 않습니다(`hidden`은 스크롤 영역을 만들어 헤더의 `position: sticky`가 깨지므로 쓰지 않음). 그 컨테이너 밖에 있는 요소 — `position: fixed` 고정 영역과 `body`에 포털로 붙는 요소(하단 고정 영역, 시트, 모달, 드로워) — 는 각자 `max-width: var(--layout-max-width)`를 겁니다. 시트·모달 뒤의 딤도 마찬가지라서, 겹쳐 뜨는 것이 컨테이너 바깥 회색 영역을 덮지 않습니다.
- 라이트 모드만 있습니다. 다크 모드는 없습니다.
- 단위는 rem입니다(1rem = 16px, 루트 font-size는 바꾸지 않음). 피그마 px 값은 16으로 나눠 씁니다(10px → 0.625rem). 테두리 같은 선만 px로 씁니다.
- 폰트: 파일은 woff2만 씁니다.
    - Pretendard(본문): `pretendard` 패키지의 dynamic subset 파일을 씁니다(굵기마다 글자 묶음별로 `unicode-range`로 나뉘어 있어 화면에 나온 글자가 든 묶음만 받습니다. 통파일은 굵기마다 약 770KB). `@font-face` CSS는 `pnpm gen:fonts`(`scripts/gen-pretendard-css.mjs`)가 `public/fonts/pretendard/pretendard.<내용 해시>.css`로 만들고, 그 주소를 `app/fonts/pretendard-css.ts`로 만듭니다. 손으로 고치지 않습니다. `app/layout.tsx`는 이 CSS를 import하지 않습니다. import한 CSS 파일은 다 받을 때까지 모든 화면의 첫 그리기를 막기 때문입니다. 대신 `react-dom`의 `preload()`로 미리 받기를 걸고, 짧은 인라인 스크립트로 붙입니다. 스크립트로 붙인 스타일시트는 그리기를 막지 않습니다. 이 묶음의 글자는 전처럼 파일이 올 때까지 대체 글꼴로 보입니다(`font-display: swap`). 이 CSS가 가리키는 woff2(269개, 약 3.4MB)는 저장소에 넣지 않습니다. `pnpm dev`와 `pnpm build`가 `pretendard` 패키지에서 `public/fonts/pretendard/<버전>/`으로 복사합니다(`scripts/copy-pretendard-fonts.mjs`, gitignore 대상). `next.config.ts`가 `/fonts/pretendard/*`를 1년 캐시합니다(`immutable`. CSS 이름에 내용 해시, woff2 폴더에 버전이 있습니다). 서비스 워커는 이 파일들을 미리 저장하지 않습니다(`app/serwist/[path]/route.ts`의 `globIgnores`). 굵기는 쓰는 것만 400/500/700/800입니다(400은 `Remake/content-regular`·`Remake/error` 텍스트 스타일, 800은 마트 배지). 굵기 800은 마트 배지 약어(`StoreBadge/stores.ts`의 `label`, 스크립트가 직접 읽음)와 코치 마크의 마트 표시(`COACH_MARK_TEXT`) 글자가 든 묶음만 남깁니다. 약어를 바꾸면 스크립트를 다시 실행합니다. 다시 실행하지 않으면 새 글자가 대체 글꼴로 보일 수 있습니다. 굵기를 더하려면 스크립트의 `WEIGHTS`를 고치고 다시 실행합니다. 글꼴 이름은 `Pretendard`이고, `tokens.css`의 `--font-family-base`가 이 이름을 씁니다.
    - 미리 받기: 거의 모든 화면이 쓰는 글자 묶음(스크립트의 `PRELOAD`: 91, 89, 90번)은 그 CSS에서 빼고 `app/fonts/pretendard-preload.ts`(생성 파일)에 `next/font/local` 호출로 만듭니다. `font-family`는 `Pretendard`, `unicode-range`는 그 묶음의 범위입니다. 이 묶음은 모든 화면이 굵기 2~4개로 쓰므로 굵기별 파일 대신 가변 글꼴 파일(`PretendardVariable`, 묶음마다 파일 하나, 세 묶음 약 80KB)을 씁니다. 스크립트는 같은 가변 파일을 굵기(400/500/700/800)마다 따로 선언하므로 브라우저는 파일을 한 번만 받습니다. 굵기 범위(`45 920`)로 선언하지 않습니다. 범위로 선언한 글꼴과 그 CSS의 굵기 하나짜리 선언은 한 글꼴로 이어지지 않아, 브라우저가 둘 중 하나만 골라 다른 묶음의 글자가 대체 글꼴로 보입니다. 나머지 묶음은 굵기별 파일로 둡니다. 화면마다 굵기 1~2개만 쓰므로 굵기 하나의 약 2.2배인 가변 파일이 더 큽니다. `app/layout.tsx`가 이 파일을 불러오므로 모든 화면에 `<link rel="preload">`가 붙어, 화면을 처음 그리기 전에 받기 시작합니다. 묶음은 화면들이 실제로 받는 묶음을 재서 고릅니다. 대부분의 화면이 쓰지 않는 묶음을 미리 받으면 데이터만 낭비합니다.
    - 대체 글꼴 크기: `app/fonts/pretendard-fallback.css`에 `Pretendard Fallback Malgun`(Windows)과 `Pretendard Fallback Noto`(Android)를 `local()`로 정의하고, 글자 범위(한글, 띄어쓰기, 영문·기호, 숫자)별로 `size-adjust`·`ascent-override`·`descent-override`를 줍니다. `globals.css`의 `--font-pretendard`가 이 둘을 `--font-family-base`의 `Pretendard` 바로 뒤에 넣습니다. 그래서 Pretendard를 받는 동안에도 글자 폭이 거의 같고, Pretendard로 바뀔 때 줄바꿈이 달라지지 않습니다. 값은 Pretendard와 잰 폭 비율입니다(파일 머리말 참고). iOS·macOS 글꼴(Apple SD Gothic Neo)은 맞추지 않았습니다.
    - GmarketSans(로고 글자 전용): `app/fonts/fonts.ts`에서 `next/font/local`로 불러오고 `app/layout.tsx`의 `<html>`에 붙입니다. 굵기 300/500/700, `preload: false`. `font-family: var(--font-family-logo)`(`globals.css`에 정의)로 씁니다. 다른 글자에는 쓰지 않습니다. 예외로 전체 화면 실패 안내(`app/_components/FailurePage`)의 영문 제목("404 Error", "Time out", "Failed")은 파일에 이미 있는 영문·숫자만 쓰므로 이 글꼴을 씁니다. 로고 글자는 "REMAKE"(헤더·로그인)와 "리메이크"(스플래시)뿐이라 파일에는 U+0020-007E와 한글 네 글자(U+B9AC, U+BA54, U+C774, U+D06C)만 남겼고(굵기마다 약 0.5MB → 약 18KB), `@font-face`에도 그 `unicode-range`를 줍니다. 원본은 SIL OFL 1.1이고 "Gmarket Sans Font"가 예약 글꼴 이름이라, 잘라낸 파일(`GmarketSans-*.logo.woff2`)은 글꼴 안 이름을 "REMAKE Logo"로 바꾸고 저작권·라이선스 정보는 그대로 둡니다. 로고 폰트에 다른 글자를 쓰려면 원본을 fontTools(`pyftsubset`)로 다시 잘라야 합니다.
- 화면 전체 높이는 `100dvh`, 하단 고정 요소는 `env(safe-area-inset-bottom)`을 더합니다.
- 대부분 플랫하게 만들고, 글래스 효과는 피그마에서 글래스가 걸린 요소에만 씁니다.
- 두 줄 이상으로 줄바꿈되는 글은 줄 간격을 150%로 줍니다(`font` 토큰 뒤에 `line-height: 1.5`). 피그마 텍스트 스타일이 140%여도 마찬가지입니다. 한 줄짜리 글은 토큰의 줄 간격을 그대로 씁니다.
- 상호작용을 나타내는 색(파란색 `--color-text-primary`·`--color-brand-primary`와 링크 스타일)은 버튼과 링크에만 씁니다. 일반 글자·숫자·꾸밈에는 쓰지 않아서, 파란색이 늘 "누를 수 있다"는 뜻이 되게 합니다. 예외 하나(사용자 결정 2026-12-08): 레시피 탭 제목 "사용자 레시피 N"(`SavedRecipeSection`)의 숫자 N은 피그마대로 `--color-text-primary`를 씁니다. 묻지 않고 다른 숫자로 넓히지 않습니다.
- 플레이스홀더를 레이블 대신 쓰지 않습니다. 모든 입력칸에는 보이는 레이블(또는 스크린 리더가 읽는 `<label>`)을 두고, 플레이스홀더는 예시 값만 보여 줍니다.
- 글자 입력칸(`TextField`, `SearchField`)은 값이 있으면 오른쪽에 지우기 버튼(✕, `app/_components/InputClearButton`)을 보입니다(피그마 5780-4568, 5991-7263). 사용자가 지운 것처럼 `input` 이벤트로 비우므로 `useState` 값도 React Hook Form `register` 값도 `onChange`로 함께 비워집니다. 기본으로 켜져 있고, 디자인에 지우기 버튼이 없을 때만 `clearable={false}`를 넘깁니다. 라벨을 입력칸 밖에 따로 둔 칸에는 `clearLabel`(예: "레시피 제목 지우기")을 넘깁니다.
- 선택지 묶음(라디오, 세그먼트 컨트롤, 칩, 선택 시트, 휠)에는 기본 옵션을 지정합니다. 아무것도 고르지 않은 상태로 시작하지 않고, 가장 많이 쓰거나 가장 안전한 옵션을 미리 골라 둡니다. 예외: 사용자가 그냥 지나쳤을 때 잘못 미리 고른 값이 그대로 저장되는 선택지(예: 재료 카테고리. 단위 찾기, 카테고리 이미지·필터, 이벤트 `category_code`에 쓰임)는 비워 둡니다. 사용자가 고르기 전에는 저장 버튼이 꺼져 있습니다.
- 스타일 파일은 컴포넌트와 같은 폴더에 같은 이름으로 둡니다. 예: `IngredientCard.tsx` + `IngredientCard.module.css`

### 6.1 시맨틱 HTML

- 태그는 모양이 아니라 의미와 용도에 맞게 선택합니다. 이동에는 `href`가 있는 `a`, 실행·저장에는 `button`을 쓰고, 클릭 가능한 `div`로 대신하지 않습니다. 예: 상세 이동은 링크, 저장 동작은 버튼입니다.
- 목록은 `ul`·`ol`과 `li`, 표 형태의 데이터는 제목 셀을 갖춘 `table`로 표현합니다. 단순 배치에는 의미 없는 컨테이너를 사용하고 모든 영역을 `section`으로 만들지 않습니다. `section`을 쓸 때는 제목을 두고 `aria-labelledby`로 연결합니다.
- 입력은 기본 폼 요소와 연결된 `label`을 사용합니다. placeholder만으로 이름을 대신하지 않습니다. 제출에 실패하면 첫 번째 오류 입력으로 포커스를 옮깁니다. 정보 이미지에는 의미 있는 `alt`, 장식 이미지에는 빈 `alt`를 제공합니다.

내용의 관계를 적절한 요소로 표현하는 기준은 [W3C 페이지 구조 가이드](https://www.w3.org/WAI/tutorials/page-structure/)를 따릅니다.

### 6.2 랜드마크 및 키보드 접근성

- 페이지 공통 머리말은 `header`, 주요 탐색은 `nav`, 본문은 `main`, 공통 꼬리말이 있으면 `footer`로 구분합니다. 활성 본문 `main`은 하나로 유지하고 레이아웃과 페이지에서 중복 생성하지 않습니다. 글 내부의 `header`·`footer`는 페이지 전체 랜드마크와 구분합니다. 같은 종류의 탐색 영역이 여러 개라면 이름으로 구별합니다.
- 반복 탐색을 건너뛰는 ‘본문 바로가기’를 제공하고, DOM 순서와 읽기·포커스 순서를 일치시킵니다. 양수 `tabindex`로 순서를 강제하지 않고 포커스 표시가 보이도록 유지합니다.
- 모든 조작을 키보드로 수행할 수 있게 합니다. 예: Tab·Shift+Tab으로 이동하고 기본 버튼은 Enter·Space로 실행합니다. 모달은 열릴 때 내부로 포커스를 옮기고 내부에서 순환시키며, 닫기 동작·Escape를 제공하고 닫힌 뒤 실행 요소로 복귀시킵니다. 모달·바텀시트·드로어에는 `role="dialog"`, `aria-modal="true"`, `aria-labelledby`를 붙이고, 뒤 배경은 `inert`로 만듭니다.
- 상태·오류를 색상만으로 구분하지 않고 문구도 제공합니다(예: 카테고리 색 + 카테고리 이름). 확대나 좁은 화면에서도 내용과 조작 요소가 가려지지 않게 합니다.
- 터치 영역은 최소 44×44px, 글자 색 대비는 4.5:1 이상입니다.
- `prefers-reduced-motion: reduce`이면 애니메이션을 줄입니다.
- 검사: `pnpm lint`에서 jsx-a11y 규칙(`eslint-config-next`에 포함)을 통과해야 합니다. 화면을 완성하면 axe나 Lighthouse 접근성 검사로 확인합니다.

랜드마크는 [W3C 페이지 구조 가이드](https://www.w3.org/WAI/tutorials/page-structure/), 키보드 조작은 [W3C 키보드 접근성 가이드](https://www.w3.org/WAI/WCAG22/Understanding/keyboard.html)를 참고합니다.

### 6.3 WAI-ARIA 사용 기준

기본 HTML의 의미와 동작을 우선 사용하고, 이것만으로 전달하기 어려운 이름·상태·변경 알림에 ARIA를 보완합니다. 기본 역할을 중복 지정하거나 실제와 다른 상태를 선언하지 않습니다. ARIA를 붙이는 것만으로 키보드 동작이 생기지는 않습니다. [W3C ARIA 적용 원칙](https://www.w3.org/WAI/ARIA/apg/practices/read-me-first/)

| 속성                                                    | 적용 기준과 간단한 예시                                                                                                                                                                                                                                            |
| ------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| `aria-label`                                            | 보이는 이름이 없는 아이콘 버튼 등에 ‘닫기’처럼 목적을 부여합니다. 보이는 텍스트나 `label`이 있으면 우선 사용하고 접근 가능한 이름에 해당 문구를 포함합니다.                                                                                                        |
| `aria-expanded`                                         | 사용자 정의 펼침 버튼에 실제 열림·닫힘 상태를 반영합니다. 필요하면 `aria-controls`로 대상 ID를 연결합니다. 예: 접힌 상태는 `false`, 펼친 상태는 `true`.                                                                                                            |
| `aria-live`                                             | 포커스를 옮기지 않는 저장 결과·로딩 완료 안내(토스트, OCR 결과, 생성 완료)에 사용합니다. 예: 미리 마련한 `polite` 알림 영역의 문구를 ‘저장되었습니다’로 갱신합니다. 긴급한 알림에만 `assertive` 또는 `role="alert"`를 사용하고 같은 안내를 중복 낭독하지 않습니다. |
| `aria-describedby`·`aria-invalid`                       | 입력의 도움말·오류 문구를 연결하고 검증 오류 상태를 반영합니다. 예: 입력값은 유지하면서 해당 필드의 오류 이유를 안내합니다.                                                                                                                                        |
| `aria-hidden`                                           | 장식 아이콘에 `aria-hidden="true"`를 붙입니다. 아이콘만 있는 버튼에는 그래도 `aria-label`이 필요합니다.                                                                                                                                                            |
| `role="tablist"`·`"tab"`·`"tabpanel"`와 `aria-selected` | 탭. 선택된 탭에 `aria-selected="true"`를 붙입니다.                                                                                                                                                                                                                 |
| `aria-pressed`                                          | 토글 버튼. 예: 즐겨찾기 토글이 켜져 있으면 `true`.                                                                                                                                                                                                                 |
| `aria-busy`                                             | 내용을 불러오는 동안 그 영역에 `true`를 붙입니다.                                                                                                                                                                                                                  |

펼침 상태는 [W3C Disclosure 패턴](https://www.w3.org/WAI/ARIA/apg/patterns/disclosure/), 동적 안내는 [W3C 상태 메시지 가이드](https://www.w3.org/WAI/WCAG22/Understanding/status-messages.html)를 따릅니다.

### 6.4 기본 SEO

- 화면 내용을 식별하는 고유하고 간결한 `title`과 실제 내용을 요약한 `meta description`을 제공합니다. 예: `화면 이름 | REMAKE`. 제목과 설명에 개인 정보는 넣지 않습니다.
- 페이지 대표 제목은 프로젝트 기준으로 하나의 `h1`을 사용하고 하위 내용을 `h2`~`h6`로 논리적으로 구성합니다. 글자 크기를 맞추려고 제목 단계를 선택하거나 건너뛰지 않습니다.
- 링크 문구는 목적지를 설명하고 이미지 대체 텍스트는 내용의 의미를 전달합니다. 제목·설명에 무관한 키워드를 반복하지 않습니다.
- 로그인해야 쓰는 화면(냉장고·영수증·식단표 등)은 검색에 노출할 내용이 없으니 `robots: { index: false }`로 둡니다. 색인 대상은 로그인·소개 화면 같은 공개 화면뿐입니다. REMAKE는 로그인 없이 쓸 수 없어서 SEO 효과도 공개 화면에 한정됩니다. 비공개 데이터 접근은 인증·권한으로 보호하며 검색 제외 설정을 접근 제어 수단으로 사용하지 않습니다.
- 루트 `layout.tsx`에 `metadata`(title template, description, openGraph, twitter, icons, manifest)와 `viewport`(themeColor, `width=device-width`, `viewportFit: "cover"`)를 둡니다. 페이지마다 자기 `metadata`(title, description)를 둡니다.
- 링크 미리보기(오픈 그래프, 트위터 카드): 루트 `metadata`가 `env.siteUrl`(`NEXT_PUBLIC_SITE_URL`, 기본값 `https://remake.newlecture.com`)로 `metadataBase`를 정하고, `openGraph.images`와 `twitter.images`는 `public/images/og-image.jpg`(1200×630, 피그마 `오픈 그래프` 6416:7376을 수정 없이 내보낸 파일)를 가리킵니다. 이미지를 바꿀 때는 그 프레임을 다시 내보내 파일만 교체합니다. `app/opengraph-image`는 이 설정을 덮어쓰므로 만들지 않습니다.
- `app/sitemap.ts`, `app/robots.ts`를 둡니다.
- 데이터 기반 메타데이터(예: 공유 레시피의 OG 제목·이미지를 만드는 `generateMetadata`)는 서버에서 백엔드를 불러야 합니다. 먼저 물어봅니다(§5).

제목·설명 등 기본 검색 표현은 [Google SEO 기본 가이드](https://developers.google.com/search/docs/fundamentals/seo-starter-guide), 제목 계층은 [W3C 페이지 구조 가이드](https://www.w3.org/WAI/tutorials/page-structure/)를 참고합니다.

## 7. PWA · TWA

- 서비스 워커는 `pnpm build && pnpm start`에서만 켜집니다. 개발 모드와 MSW 사용 중에는 꺼집니다(같은 scope 충돌 방지).
- 서비스 워커(`/serwist/sw.js`)는 빌드할 때 미리 생성되어야 합니다(`pnpm build` 결과에서 `●`). standalone 운영 서버에는 esbuild와 `app/sw.ts`가 없어서, 요청할 때 생성되는 `ƒ` 라우트가 되면 500 오류가 납니다.
    - `cacheComponents`가 켜져 있어서 라우트 세그먼트 설정(`dynamic`, `revalidate`, `dynamicParams`)은 무시되거나 빌드 오류가 납니다. `createSerwistRoute`가 주는 이 값들을 다시 내보내지 않습니다.
    - `app/serwist/[path]/route.ts`는 워커 번들링을 `"use cache"` 함수 안에서 합니다. 그래서 esbuild가 오래 걸려도 항상 미리 생성됩니다. 정적이어야 하는 다른 `GET` Route Handler도 같은 방식을 씁니다.
    - 그 함수는 `cacheLife("max")`를 호출합니다. `sw.js`는 빌드할 때만 바뀌는데, 기본 프로필(15분마다 다시 생성)을 쓰면 운영 서버가 뒤에서 번들링을 다시 시도합니다. esbuild가 없어 실패하고, 시도할 때마다 에러 로그가 남습니다. 어느 경우든 기존 `sw.js`는 계속 응답됩니다.
    - 그 결과 `sw.js`에는 `Cache-Control: s-maxage=2592000`(30일)이 붙습니다. 브라우저는 `s-maxage`를 무시하지만, 앱 앞에 공유 캐시(CDN이나 프록시 캐시)를 두면 배포 뒤에도 예전 서비스 워커가 나갈 수 있습니다. `/serwist/` 경로는 공유 캐시에서 제외합니다.
    - 서비스 워커나 이 라우트를 바꾼 뒤에는 `pnpm build` 결과에 `/serwist/sw.js`가 `●`로 나오는지, `.next/server/app/serwist/sw.js.body` 파일이 있는지 확인합니다.
- 미리 저장(`app/serwist/[path]/route.ts`): 설치할 때 `.next/static`과 `public/`을 저장하되, `public/images/`와 `public/logo/` 아래 래스터 이미지(png·webp·jpg)는 뺍니다. 화면은 이 이미지를 `next/image`(`/_next/image?url=...`)로 받으므로 원본 주소는 온라인에서도 오프라인에서도 쓰이지 않습니다. 저장하면 첫 방문 때 약 8MB(256개)를 더 받았습니다. SVG나 `public/icons/`의 앱 아이콘처럼 화면이 원본 주소로 요청하는 파일은 그대로 저장합니다. `app/dev/`(운영에서 404)나 `app/admin/`만 쓰는 JS·CSS 조각도 뺍니다. 라우트가 빌드 결과의 `*_client-reference-manifest.js`에서 찾고, 다른 화면이 하나라도 쓰는 조각과 어느 매니페스트에도 없는 조각(지연 로딩)은 남깁니다. 관리자 화면은 열 때 조각을 받고 런타임 캐시에 둡니다.
- 런타임 캐시(`app/sw.ts`): 같은 주소의 `/api/` 요청은 늘 `NetworkOnly`로 보내고 저장하지 않습니다(#188). 이 규칙을 Serwist `defaultCache` 앞에 둡니다. 기본 `/api/` 규칙은 GET 응답을 24시간 저장해 두고 오프라인이거나 10초 넘게 걸리면 대신 보여 주는데, 그러면 로그아웃·계정 전환 뒤에도 앞 계정의 데이터가 보일 수 있기 때문입니다. 나머지 `defaultCache` 규칙(정적 파일·이미지·페이지)은 그대로 씁니다.
- 기기 푸시는 없습니다. 알림은 앱 안에서만 보여 줍니다: 모든 탭 화면 상단의 알림 띠(API 43)와 알림 화면(API 44). 서비스 워커는 푸시와 알림 클릭을 처리하지 않습니다.
- 앱 아이콘(#188): `public/icons/icon-192.png`, `icon-512.png`, `icon-maskable-512.png`를 `app/manifest.ts`에 등록했고, `app/apple-icon.png`(180)는 아이폰 홈 화면 아이콘, `app/favicon.ico`(16/32/48 PNG 묶음)는 브라우저 탭 아이콘으로 Next 파일 규칙에 따라 붙습니다. 모두 피그마 디자인 시스템 > 앱 아이콘(6318:5953: 1024×1024, 흰 배경을 끝까지 채우고 로고 폭 780으로 마스커블 안전 영역 안)에서 만들어서, 마스커블 아이콘도 같은 그림입니다. 로고가 바뀌면 그 프레임을 1024로 내보내 다섯 파일을 다시 만듭니다.
- TWA 배포 전 남은 준비물: `public/.well-known/assetlinks.json`(앱 서명 SHA-256), HTTPS 도메인

### 7.1 뒤로가기로 시트 닫기

- 바텀시트·모달·드로어는 방문 기록을 건드리지 않습니다. URL도 바꾸지 않고 `history.pushState`도 쓰지 않습니다(열림 여부는 로컬 상태).
- 닫기는 공통 훅 `useBackToClose(isOpen, onClose)`(`app/_hooks/`, `useDialogLayer`가 씀) 하나로 처리합니다. 컴포넌트에서 `popstate`를 직접 다루지 않습니다.
- 크롬 계열(TWA 포함)은 `CloseWatcher`로 안드로이드 뒤로 버튼과 Esc를 닫기 요청으로 받아, 페이지 이동 없이 열린 시트만 닫습니다. `CloseWatcher`는 방문 기록을 쓰지 않습니다.
- `CloseWatcher`가 없는 브라우저(사파리, 파이어폭스)는 Esc로 닫습니다. 뒤로가기(iOS 밀어서 뒤로)는 평소처럼 이전 화면으로 갑니다.
- 시트가 열린 화면이 숨겨지면(시트 안에서 다른 화면으로 이동, 뒤로가기) 시트를 닫습니다. `cacheComponents`라 이전 화면은 상태를 가진 채 남아 있어서, 닫지 않으면 돌아왔을 때 시트가 열린 채 보입니다.
- 시트·모달이 열려 있는 동안 뒤 화면은 스크롤되지 않습니다. `useDialogLayer`가 `app/_lib/page-scrollbar.ts`의 `setPageScrollLocked`로 막고, 이 함수는 `body`에 붙인 OverlayScrollbars(`AppProviders`에서 하이드레이션 뒤 라이브러리를 받으면 만듦, `app/_lib/overlay-scrollbar.ts`의 `loadOverlayScrollbars`)의 overflow 옵션을 바꿉니다. 이 스크롤바는 자리를 차지하지 않아서, 막으면서 스크롤바가 사라져도 가운데 화면이 좌우로 움직이지 않습니다. 기본 스크롤바가 원래 겹쳐 그려지는 곳(폰)에서는 이 인스턴스를 만들지 않고(`cancel.nativeScrollbarsOverlaid`), `setPageScrollLocked`가 대신 `html`에 `overflow: hidden`을 줍니다. 거기서는 기본 스크롤바도 자리를 차지하지 않습니다. 라이브러리를 받기 전에 열린 시트도 같은 방법으로 막고, 그 사이 인스턴스가 만들어졌더라도 풀 때 `html`을 되돌립니다. 폰에서도 만들었더니 우리 스크롤바와 브라우저가 그리는 스크롤바(예: 삼성 인터넷의 맨 위로 버튼을 누른 뒤)가 두 개 보였습니다. 막는 동안에는 같은 함수가 Lenis(`app/_lib/smooth-scroll.ts`)도 멈춥니다. `html`이나 `body`에 직접 `overflow: hidden`을 줘서 막지 않습니다.
- `onClose`에는 닫힌 상태만 반영합니다. 화면이 숨겨질 때도 불리기 때문입니다. 취소 기록 같은 다른 동작은 넣지 않고 취소 버튼용 처리 함수에 넣습니다. 확인 뒤 다른 화면으로 갈 때는 먼저 닫고 이동합니다.
- 시트가 겹쳐 열려 있으면 가장 위의 것만 닫습니다.

### 7.2 페이지 푸시 전환 (#390)

- `/user/**` 화면 이동은 React `<ViewTransition>`과 Next `transitionTypes`를 씁니다. 별도 애니메이션 라이브러리는 없습니다.
- `/user/**/page.tsx`마다 `app/_components/PageTransition`으로 감쌉니다(layout과 `/user/template`은 목록→상세처럼 같은 영역 안 이동에서 remount되지 않아 enter/exit가 빠짐).
- 방향 태그(`app/_lib/nav-transition.ts`): `nav-forward`(더 깊은 화면), `nav-back`(명시적 부모 `pushBack`/`replaceBack`), `nav-tab`(상단 탭·리다이렉트성 `replace`). 타입이 없는 이동(`router.back()`, OS·브라우저 뒤로)은 슬라이드하지 않습니다 — `history.back()`은 `transitionTypes`를 받지 못합니다(Next 문서).
- `SubHeader`의 `backHref`는 이 탭에 이전 기록이 없을 때만 쓰는 `useGoBack` fallback입니다(`replaceBack` + `nav-back`). 기록이 있으면 ←는 기기 뒤로 가기와 같이 `router.back()`입니다. ←에 `Link`/`push`를 쓰지 않습니다(기록이 쌓임).
- 고정 UI는 그대로 둡니다: `MainHeader` / `SubHeader` / `BottomBar` / flash 토스트 호스트에 `view-transition-name`, `app/globals.css`에서 그룹 애니메이션을 끕니다. 드로워는 `SubHeader`에 `shareTransitionName={false}`를 넘겨 이름이 겹치지 않게 합니다.
- `prefers-reduced-motion`이면 움직임을 끕니다. 미지원 브라우저는 애니메이션 없이 이동합니다.

## 8. 개발 흐름

1. 백엔드 API가 없으면 `mocks/handlers.ts`에 더미 응답을 먼저 만들고 화면을 개발합니다.
2. 백엔드 API가 나오면 `pnpm gen:api`로 타입을 다시 생성하고 MSW 핸들러를 실제 스펙에 맞춥니다.
3. PR 전에 `pnpm lint && pnpm typecheck && pnpm build`가 통과해야 합니다.

TypeScript는 `strict` 모드이고 `any`는 쓰지 않습니다(ESLint로 막음).

## 9. 남은 결정 사항

- [x] 인증 방식과 토큰 갱신 흐름 — **[#42](https://github.com/likelion-backendschool-9th/REMAKE/issues/42) A 확정**: 액세스(30분)·리프레시(14일) JWT를 모두 HttpOnly 쿠키(`Secure; SameSite=Lax`)로 둡니다. 로그인·재발급 응답에 `accessToken`을 넣지 않습니다. `/api/...` 호출은 `credentials: 'include'`, `Authorization: Bearer`와 JS에서 읽을 수 있는 토큰 저장은 쓰지 않습니다. 로컬(출처가 다름)에서는 백엔드가 credentials CORS를 허용해야 합니다.
- [ ] 공용 컴포넌트 목록 확정 (디자인 시안 기준)
- [x] 프론트 CI — `.github/workflows/frontend-ci.yml`이 `dev`·`main` 대상 PR에서 `pnpm lint` · `pnpm typecheck` · `pnpm build`를 돌립니다([`ci.md`](./ci.md)).
- [x] 배포 환경 — `compose.prod.yml`의 `frontend-blue`·`frontend-green` 컨테이너를 nginx(`deploy/nginx/`) 뒤에 두고, `.github/workflows/frontend-cd.yml`이 배포합니다([`deployment.md`](./deployment.md)).

## 10. 제품 정책에서 온 UI 규칙

출처: [`docs/agent/spec/domain-rules.md`](../agent/spec/domain-rules.md)(영문). 화면은 피그마를 따릅니다.

- **AI에 자유 입력 금지.** 레시피 커스텀(재료, 맛, 조리 시간, 도구, 방식, 요리 유형, 제외 알레르기)과 식단표 설정(시작일, 목적, 끼니, 인원)은 모두 선택식입니다. ID와 enum을 보냅니다.
- **소비기한 상태**: 서버가 준 `status`와 `dDay`를 보여 줍니다(DANGER = 지났거나 D-DAY, SOON = D-1~D-3, OK = 그 이후). 기기 시계로 다시 계산하지 않습니다. 예외: 등록 전 OCR 결과(p3.3)는 저장 전이고 사용자가 소비기한을 고치므로 서버 값이 없어, KST 날짜로 계산합니다(`app/user/receipt/scan/_lib/scan.ts`의 `getExpiry`).
- **오늘 날짜**: 화면에서 오늘 날짜가 필요하면(월 고르기, 미래 날짜 막기, D-N) `dayjs()` 대신 `app/_lib/dayjs.ts`의 `todayInKst()`를 씁니다. 서버는 KST로 날짜를 세므로, 다른 시간대 기기에서는 자정 근처에 하루가 어긋납니다.
- **문구 말투**(2026-12-08 결정): 화면 문장은 모두 "요"로 끝냅니다("삭제할까요?", "없어요", "저장했어요"). "습니다/습니까"는 쓰지 않습니다. `app/_lib/legal/`의 법적 문서(이용약관, 개인정보 처리방침, 결제 약관)만 "다"로 끝냅니다. "하다/되다"는 앞말에 붙여 쓰고("등록하기", "추가할", "완료됐어요"), 보조 용언은 띄어 씁니다("해 주세요", "알려 드려요"). 표기는 "소비기한", "인증번호", "이용약관", "개인정보 처리방침", "사이트맵", "더 보기", "N일 치"로 맞춥니다.
- **문구**: "AI가 생성한 레시피" 문구와 "참고용 식단" 문구는 넣지 않습니다(정책정의서 v4: 둘 다 피그마에 없음). AI 결과 면책은 이용 약관 제5조에만 둡니다(11/24 약관 결정).
- **영수증 흐름**: 촬영 → 로딩 화면(동기 대기) → 결과·확인 화면 → 저장. 사용자가 확정하기 전에는 아무것도 저장하지 않습니다. 결과 화면을 나가면 OCR 결과를 버리고 `receipt_result_abandoned`를 보냅니다. 확정한 영수증은 수정할 수 없고 삭제만 됩니다. 재료 정보는 나중에 냉장고에서 고칩니다.
- **영수증 수량 안내(#553)**: needsQuantityConfirmation을 등록 payload 검증과 결과 표시에 함께 사용해요(수량 누락·0 이하·확인 플래그). 기존 소비기한 안내 아래 inline InfoBox를 재사용하고 한 품목은 이름·여러 품목은 개수와 기존 품목 수정 링크 이용 방법을 안내해요. live 영역을 유지하고 수량 안내가 있을 때만 해당 ID를 등록 버튼 설명으로 연결해요. 수정/삭제 후 갱신·제거하며 매장/날짜 누락만 있는 상태를 수량 오류로 안내하지 않아요. 기존 배치 토큰·등록 조건·API는 유지하고 품목명을 로그에 남기지 않아요.
- **수량 입력**: 냉장고 수량은 스테퍼가 아니라 직접 입력으로 받습니다. 숫자와 소수만 받고 분수는 받지 않습니다. 단위별 기본 한 칸(단위가 처음 정해질 때 채우는 수량, `firstAmount`)은 g·ml 50, kg·L 0.5, EA/PACK/BUNCH/PIECE/SHEET 1입니다. 냉장고 사용·폐기 시트(아래)와 요리 후 재료 차감 시트(p4.1.1.2 `CookAmountSheet`, 피그마 6553:8023: "남은 수량 <냉장고에 남은 양>", 수량 입력칸, "수정"이 있는 입력 시트)도 재료 추가·수정 시트와 같은 입력칸(안내 글자 "숫자와 소수점 아래 3자리 작성", 오른쪽에 단위, `app/_lib/amount-input.ts`)으로 받고 남은 양까지만 받습니다("남은 양은 2단까지 작성할 수 있어요". 상한은 입력칸 단위로 적어 1500g이 "1.5kg"이 아니라 "1500g"으로 보입니다). 차감 시트는 지금 뺄 양을 넣어 열고, 서버가 양을 바꾸지 못했으면 빈 칸으로 엽니다. 두 시트는 열릴 때 수량 입력칸에 포커스하고 채운 글자를 전체 선택해 두어(`data-autofocus="select"`, `useDialogLayer`), 숫자를 누르면 미리 채운 양이 덮어써집니다(20이 든 칸에서 5를 누르면 205가 아니라 5). 냉장고는 단위 9개(G, KG, ML, L, EA, PACK, BUNCH, PIECE, SHEET)만, 레시피는 14개 모두 쓰고 레시피 수량은 1/2, 1/3, 1/4로 보여 줄 수 있습니다. 재료 추가·수정(냉장고 p2.1·p2.2, 영수증 p3.3.1·p3.3.2)의 수량은 시트로 받습니다(`IngredientAmountSheet`: 서버 `@Digits(fraction = 3)`처럼 소수점 아래 3자리까지 숫자, `app/_lib/amount-input.ts`. 0.985 L, 1.25 kg처럼 저장된 값을 열어도 오류가 나지 않음). 냉장고 재료 수정에서 사용·폐기 기록이 있는 재료(API 13 `amountEditable=false`)는 행 이름을 "남은 양"으로 바꾸고, 시트가 지금 남은 양까지만 받습니다(`IngredientForm`의 `amountMax` → 시트 `max`, `amountSchemaWithMax`, #609: "남은 양은 0.985L까지 작성할 수 있어요". 최솟값은 0보다 큰 값 그대로). 단위가 정해지기 전에는 수량 행이 꺼져 있고, 시트에는 "• 재료 무게는 포장 단위가 아닌 g, ml로 치환돼요"를 보입니다. 단위는 서버의 사전 단위입니다(#588): 같은 재료가 여러 단위로 쌓이면 안 되고, 서버도 사전 단위와 다른 `confirmedUnit`을 거절합니다. 예외(#642): 단위 출처가 `DEFAULT`(재료명이 사전에 없어 서버가 개로 정함, API 14 `unitSource`·API 20 스캔 품목)면 시트에 단위 칩 9개를 보이고 사용자가 단위를 고릅니다(피그마 6515:11426, 6338:5248, 6515:11538). 재료를 처음 넣는 화면만 허용합니다: 냉장고 재료 추가(p2.2)와 영수증 재료 수정·추가(p3.3.1·p3.3.2, 아직 등록 전), `IngredientForm`의 `unitChoice`. 냉장고 재료 수정(p2.1)은 칩을 보이지 않고(서버가 수정에서는 단위를 바꾸지 않음), `CATALOG` 단위는 칩 줄 자체가 없습니다(피그마 6502:11150). 칩을 고르면 입력칸을 비워 새 단위로 숫자를 쓰게 합니다(서버는 구매 개수를 다른 단위의 수량으로 바꾸지 않음). 고른 단위는 따로 기억하지 않고 입력 값에서 계산합니다(`unitSource`가 `DEFAULT`이고 단위가 개가 아님, `pickedUnitOf`). 그래서 밖에서 입력이 바뀌어도(단위 재확인, 다시 연 영수증 품목) 어긋나지 않습니다. 재료명·카테고리로 단위를 다시 받았을 때 여전히 `DEFAULT`면 고른 단위와 수량을 그대로 두고(ml을 고른 뒤 카테고리를 골라도 250 ml 유지), 다른 사전 단위가 오면 고른 단위로 쓴 수량을 비웁니다(`unit-amount.ts`의 `afterUnitLookup`). 같은 카테고리를 다시 확인하면 단위를 다시 묻지 않습니다. 영수증에서 단위만 바꾼 경우(1개 → 1 L)도 수량을 고친 것으로 셉니다(`receipt_item_edited`의 `edit_field=amount`, `editedItemCount`). 고른 단위는 `confirmedUnit`으로 보냅니다(API 15, API 21). 영수증 시트(`variant="receipt"`)는 g·kg / mL·L이면 "• 구매한 총 무게를 입력해 주세요" / "• 구매한 총 용량을 입력해 주세요"를 먼저 보입니다(#608). 입력 카드 아래에는 `InfoBox variant="section"`으로, 추가 화면(p2.2·p3.3.2)은 "정보를 구체적으로 입력할수록 …"을, 수정 화면(p2.1·p3.3.1)과 OCR 결과(p3.3)는 "무게와 소비기한은 추정값이니 확인해 주세요. …"를 보이고, 수정 화면 위 재료는 50×50 칸으로 보입니다. 냉장고 재료 추가·수정에서는 재료명 시트에서 확인을 누르면 API 14가 단위를 돌려줄 때까지 시트를 연 채 버튼을 로딩으로 두고(`IngredientForm`의 `waitForUnitOnName`), 수량은 한 칸으로 채우지 않고 빈 칸으로 시작하며(`fillAmountOnUnit={false}`), 재료 추가 화면은 재료명 시트를 연 채로 들어옵니다.
- **냉장고 재료 시트와 커스텀 레시피 재료**: 냉장고 행을 누르면 뜨는 시트는 재료 추가 / 사용했어요 / 버렸어요 세 칸입니다(피그마 6553:7918, 기본 사용했어요). 사용했어요·버렸어요는 남은 양 전부를 채운 수량 입력칸(스크린 리더 이름 "사용 수량" / "버린 수량")이 있고 "확인"으로 확인합니다(API 18). 남은 양보다 많이 쓰면 "확인"이 꺼집니다. 재료 추가에는 수량 입력칸이 없습니다. API 28은 재료 id만 받으므로 피그마의 "담을 수량" 줄은 두지 않습니다(2026-12-05 결정). "커스텀 재료에 담기"는 재료 id를 커스텀 레시피 바구니(`app/_lib/custom-recipe-basket.ts`, 이 기기의 `localStorage`)에 담고 시트를 닫은 뒤, "커스텀 재료 N개를 담았어요" + "레시피 만들기"(`/user/recipe/custom`으로 이동) 스낵바를 5초 띄웁니다. 커스텀 레시피 화면은 바구니 중 지금 냉장고에 있는 재료를 미리 고른 상태로 시작합니다. 선택창에서 고를 수 없는 재료(만료·비조리 음료·간식·사전에 없는 `BEVERAGE`, 요리용 사전 음료는 허용, `isPickableIngredient` — 서버 #597·식단표 #288 F1 기준과 동일)는 빼고 바구니에서도 지운 뒤 "해당 재료는 레시피 재료로 추가할 수 없어요" 토스트를 띄우며, "재료 선택" 표시와 API 28 요청도 같은 기준을 씁니다. 재료를 다시 고르면 바구니에도 남기며, 생성에 성공하면 바구니를 비웁니다. 바구니는 화면 안내용 값이라 이벤트로 보내지 않습니다.
- **커스텀 알레르기 기본 선택과 미저장 레시피 확인**: 커스텀 레시피 화면(`p4.1.2`)은 설정에 저장된 내 제외 재료(`GET /api/v1/user/excluded-ingredients`)를 함께 불러와 알레르기 행과 `AllergenDrawer`에 기본 선택(잠금, 해제 불가)으로 표시합니다. 서버가 설정 알레르기를 항상 합집합으로 제외하는 규칙과 맞추어 함께 먹는 사람의 알레르기만 추가로 토글할 수 있으며, API 28 요청의 `allergenCodes`에는 추가 선택한 코드만 보냅니다. `GET /api/v1/user/excluded-ingredients` 조회가 실패해도 서버가 프로필 알레르기를 항상 강제하므로 화면 전체를 막지 않고 `myAllergens: []`로 렌더링합니다. 레시피 생성 결과 화면(`p4.1.3`)의 남은 횟수 토스트는 `"레시피 생성 N회 남았어요"`(`recipeQuotaLeftMessage`)를 표시하며, 저장하지 않은 상태(`saved === false`)에서 `"요리 완료"` 또는 `"레시피 다시 받기"`(남은 횟수가 있을 때)를 누르면 `ConfirmModal`(`"레시피를 저장할까요?"`)을 띄워 `"저장 안 하고 계속"`(`onCancel`)과 `"저장하고 계속"`(`onConfirm`, API 34 저장 성공 후 이동·실패 시 현재 화면 유지)을 선택하게 합니다. X·바깥 클릭·Esc는 모달만 닫고 현재 화면에 머뭅니다(`onClose`).
- **사용자 레시피 목록·미저장 3일 보관·즐겨찾기 자동 저장(#674·#681·#671)**: 레시피 홈(`p4.1`)의 `SavedRecipeSection`("사용자 레시피 N")은 필터(`ALL`·`FAVORITE`·`SHARED`·`UNSAVED`)와 정렬(`SAVED_DESC`·`SAVED_ASC`, 내 공유 글 `GET /api/v1/user/shared-recipes/mine`에서는 `SHARED_DESC`·`SHARED_ASC`로 매핑)을 제공합니다. API 33의 `ALL`·`UNSAVED`는 최근 3일 이내 미저장 빠른·커스텀 레시피를 포함하며(`saved: false`, 빨간 `"저장되지 않은 레시피"` 태그, 누르면 `/user/recipe/results/[id]`로 이동), 생성·다시 받기 성공 시 `recipeKeys.savedAll()`을 무효화합니다. 미저장 내 레시피(원본이 미저장인 공유 글 줄 포함)에서 즐겨찾기를 켜면(`PUT /api/v1/user/saved-recipes/{recipeId}/favorite`) 서버가 자동 저장(#671)하고 캐시의 `saved: true`·`expiresAt: null`과 `cartKeys.all`을 함께 갱신합니다. E46 `recipe_saved_list_viewed`는 `ALL`·`FAVORITE`에서만 보내고 `SHARED`·`UNSAVED`에서는 보내지 않습니다.
- **공유**: 사진 딱 1장(필수)과 제목(필수). 둘 다 있어야 공유 버튼이 켜집니다. 확인 모달은 없습니다. 같은 레시피는 KST 주별로 VISIBLE/HIDDEN 글 1개를 유지합니다. 삭제하면 같은 주에도 새 글로 공유할 수 있으며(#564), 삭제 후 원본 레시피 쿼리를 무효화해 shareable을 갱신합니다. 이전 글의 연결은 삭제한 ID에 남습니다. 작성자 정보는 어디에도 보여 주지 않습니다.
- **공유 제한 안내(#552)**: 레시피 상세의 shareable이 false이면 기존 SelectSheet notice에 “직접 만든 레시피만 공유할 수 있어요. 이번 주 공유 글이 남아 있으면 다시 공유할 수 없어요.”를 전달해요. 항목은 비활성화 상태로 유지하고 클릭·hover 없이 메뉴를 열면 읽을 수 있게 하며 공유 가능 상태에서는 숨겨요. 통합 boolean으로 작성자나 개별 사유를 단정하지 않고 두 공유 조건을 설명해요. 시트 스타일·삭제/확인 동작·서버 판정은 유지해요. 삭제 후 재공유 정책은 #564를 따르며 이 UI가 새 주간 제한을 추가하지 않아요. 이 레시피 메뉴에만 기존 시트 제목의 선택형 truncateTitle을 적용해 긴 제목·글자 200%에서 안내/조작부가 밀리지 않게 해요. DOM의 전체 접근성 제목과 다른 시트의 기본 동작은 유지해요.
- **식단표**: 월간 달력, 끼니 행을 누르면 레시피 상세. 빈 칸에 직접 넣는 기능은 없습니다("+"는 식단표 추가 시트 → 생성 설정). 끼니 ⋮ 시트에는 "식단 삭제"(그 칸만 지움)와 "레시피 교체"(새 레시피, 레시피 하루 횟수 1회 사용. 응답 `cartAddedCount`는 새 레시피의 부족 재료를 장바구니에 담은 개수이고, 1개 이상이면 레시피 저장과 같은 개수 토스트를 띄웁니다. #91, 2026-11-26 기획 확인)가 있습니다. 오늘 이후만 되고, 지난 날짜에는 ⋮가 없습니다. 교체에 실패하면 칸은 그대로 둡니다. `MEAL_PLAN_NO_INGREDIENTS`는 "재료가 부족해 레시피 변경에 실패했어요", `GENERATION_LIMIT_EXCEEDED`는 "오늘의 레시피 생성 횟수를 모두 사용했어요", 그 외는 "레시피 교체에 실패했어요" 토스트를 띄웁니다. 이 토스트는 두 줄을 넘기지 않습니다. 이번 달 식단표 생성 횟수가 0이면 시트의 "+"를 꺼진 색으로 두고 시트 제목 아래에 "이번 달 식단표 생성 횟수를 전부 사용했어요"를 보이며, "+"를 누르면 공통 `Snackbar`(`app/_components/Snackbar`, 5초) "식단표 생성 횟수를 모두 소진했어요"를 띄웁니다. 버튼은 기본 회원 "구독하기", 프리미엄 회원 "확인"입니다(#326). 남은 횟수는 `GET /api/v1/user/usage-quotas` 값으로 보여 줍니다.
- **장바구니**: API는 항목마다 한 행이고 출처 레시피명을 함께 줍니다(같은 재료라도 출처 레시피가 다르면 따로). 화면은 이름·단위가 같은 행을 한 줄로 묶어 레시피 이름과 수량 없이 재료 이름만 보여 줍니다(#559). 레시피가 하나뿐인 재료를 포함해 모든 줄에 "레시피 확인"이 있고, 누르면 회색 영역에 줄 합계("총 600g")와 레시피별 줄(레시피 이름·수량·파란 "냉장고 추가")이 펼쳐지며 버튼은 빨간 "리스트 닫기"로 바뀝니다(피그마 `p7-장바구니-레시피 리스트 펼치기` 6293-4911). "냉장고 추가"는 확인 창 없이 바로 API 47에 id 하나를 보내 그 행만 냉장고로 옮기고, 아래 버튼과 같은 토스트를 보입니다. 합계가 그만큼 줄고 마지막 행을 옮기면 줄도 사라지며, 실패하면 목록을 그대로 두고 오류를 알립니다. `cart_moved_to_fridge`는 서버가 남기고 프론트는 이벤트를 보내지 않습니다. 화면에는 수량 변경과 수량 변경 시트가 없습니다. API 46은 서버에 남지만 쓰지 않고, `cart_amount_changed`도 보내지 않습니다(#513, 피그마 2026-12-02 확정). 예전 레시피별 "레시피 삭제"(#513, PR #530)는 "냉장고 추가"로 바뀌었습니다(#559). 오른쪽 위 "재료 삭제"는 이전 "선택 삭제"의 이름만 바뀐 것으로 같은 삭제 모드를 열고, "삭제 취소"로 되돌립니다(#513, 2026-12-03 결정, PR #530). 묶인 줄을 선택하면 그 안의 행이 모두 선택되고, "전체 선택(N건)"은 묶은 줄 수입니다. 항목은 자동으로만 담깁니다(식단표 부족 재료, 재료 보충으로 만든 내 레시피 저장, 공유 레시피 저장). 사용자는 선택 삭제, 선택 항목 냉장고에 추가, 레시피별 행 냉장고에 추가를 할 수 있습니다. 결제나 외부 링크는 없습니다. API 45의 저장된 행은 수량이 null이 아닌 양수이고, 큰술·작은술·컵은 서버가 ml로 바꿔서 줍니다(#558). 받은 값 그대로 보이고 프론트에서 단위를 바꾸지 않습니다. 내 레시피나 공유 레시피 저장을 취소하면 서버가 그 레시피의 장바구니 행을 지우고 `cartRemovedCount`를 돌려줍니다. 화면은 장바구니를 다시 받고, 1 이상이면 "레시피와 연결된 장바구니 재료를 삭제했어요"를 띄웁니다(#559. 내 레시피 상세 "삭제하기"는 레시피 홈에서 띄우고, 0이면 "저장한 레시피를 삭제했어요"). 식단 칸에서 레시피가 빠지면(칸 삭제·교체·덮어쓰기) 그 칸에서 담은 행 중 손대지 않은 행은 빠지고, 수량을 고친 행과 저장한 레시피의 행은 남습니다(#91). 장바구니 선택 삭제는 레시피 저장·식단 배정에 영향을 주지 않습니다. nullable 최초 출처 슬롯 FK는 서버 메타데이터이며 새 응답 필드가 아닙니다. 영수증 등록은 이름·단위가 같은 행을 자동으로 차감하고(#57/#558) 0이 되어 삭제된 행 수를 반환합니다. 세 담기 경로 모두 `amount=null`, PINCH, TO_TASTE 재료는 장바구니에서 제외하고 레시피에는 유지하며 임의 수량으로 대체하지 않습니다. [PR #216의 장바구니 담당자 결정](https://github.com/likelion-backendschool-9th/REMAKE/pull/216#issuecomment-7123595032)으로 확정됐으며 미리보기 데이터로 API 수량의 nullable 여부를 판단하지 않습니다. 미리보기의 방어적인 null 표시는 유지해도 됩니다.
- **알림**은 앱 안에서만 표시합니다(기기 푸시 없음). 종류는 `EXPIRY_SOON`, `EXPIRED`, `MEAL_PLAN_COMPLETED`, `MEAL_PLAN_FAILED`입니다. 상단 알림 띠에는 미읽음 문구와 개수를 표시합니다. 미읽음이 2건 이상이면 최신 최대 5건을 세로 페이드로 순환하고(`unreadMessages`, 같은 요소의 글자만 바꾸고 들어오는 애니메이션은 `element.animate`로 다시 튼다. 새 요소로 바꾸면 새 LCP 후보로 기록된다, `app/_components/NoticeBar/hook.ts`), 미읽음이 0건이면 최신 알림이 있을 때 그 문구를 표시합니다. 목록을 열어도 읽음 상태가 유지되며, 미읽음 알림을 누르면 그 한 건만 읽음 처리합니다. 소비기한 알림은 목록에 머뭅니다. 읽음 요청이 실패해도 `MEAL_PLAN_COMPLETED`는 식단표 시작일의 식단표로, `MEAL_PLAN_FAILED`는 식단표 생성 설정으로 이동합니다. 첫 로딩에는 피그마의 p6-알람-스켈레톤을, 다음 페이지를 가져올 때는 하단 스피너를 표시합니다.
- **프리미엄**: 토스페이먼츠 카드 자동결제로 구독을 연동합니다(`/user/setting/subscription`, API 57~60). 현재 시연·배포는 토스 테스트 API·테스트 키를 사용하므로 실제 카드 대금은 청구되지 않으며, 로컬 HTTP mock과 구분합니다(#170, 결제 약관 8항). 토스 시크릿 키와 자동결제 키(billingKey)는 프론트에 보내거나 저장하지 않습니다.
- **탭 화면 헤더**: 상단 탭 화면 5개(냉장고·영수증·레시피·식단표·장바구니)는 `app/user/_components/TabScreenHeader`로 메인 헤더를 그리고, 지금 탭(`activeHref`)만 넘깁니다. 미리보기는 `notice`, `fetchNotice`, `isNoticeLoading`도 넘깁니다. 탭 목록(`MAIN_TABS`), 냉장고로 가는 로고 링크(`FRIDGE_HREF`), 설정, 알림 띠(`useNoticeBarQuery`로 API 43)는 이 헤더가 채웁니다. 헤더 동작은 화면마다가 아니라 여기서 고칩니다. `app/_components/MainHeader`는 특정 화면을 모르게 두고 주소를 prop으로 받습니다. 탭 화면을 새로 열면 `app/_lib/early-notice-summary.ts`가 `app/_providers/app-providers.tsx`를 읽을 때, 즉 하이드레이션 전에 API 43 쿼리를 시작합니다. 그래서 띠 문구(장바구니·영수증의 LCP 요소)가 하이드레이션에 왕복 한 번을 더한 만큼 기다리지 않습니다. `useNoticeBarQuery`는 하이드레이션이 끝날 때까지 스켈레톤을 두고 끝난 뒤 값을 그려, 첫 클라이언트 그림이 서버 HTML과 같습니다.
- **빠른 사용(플로팅 버튼)**: 1차 테스트 후기(핵심 기능으로 바로 못 감)로, 상단 탭 화면 5개(냉장고·영수증·레시피·식단표·장바구니) 오른쪽 아래에 "빠른 사용" 버튼을 둡니다(피그마 액션 전 6425:7622, 액션 후 6425:7749, `app/user/_components/QuickActionFab`, `app/user/layout.tsx`에 한 번 둠). 누르면 "닫기"로 바뀌고 바로 가기 4개가 차례로 아래에서 위로 페이드인되며 나타납니다: 레시피, 커스텀 `/user/recipe/custom`, 식단표 `/user/meal-plan/meal-plans/new`, 영수증 `/user/receipt/scan`. 레시피는 화면을 옮기지 않고, 레시피 홈 카드와 같은 빠른 레시피 생성 확인 모달(딤 포함)을 열어 같은 생성을 합니다(`app/user/_components/QuickRecipeFlow`: `QuickRecipeConfirmModal` → `useQuickRecipeGeneration`, API 28). 생성 중이거나 실패하면 `RecipeGenerationStatus`를 지금 화면 위에 덮어 그리고, 돌아가기·Esc·안드로이드 뒤로는 요청을 취소하고 그 화면으로 돌아오며, 성공하면 결과 화면(p4.1.3)으로 갑니다. 오늘 레시피 생성 횟수를 다 썼으면(API 27, 메뉴를 펼칠 때 받음) 레시피는 모달 대신 레시피 홈과 같은 "레시피 생성 횟수를 모두 소진했어요" 토스트를 띄웁니다. 이 공용 부분은 `/user` 레이아웃이 쓰므로 `app/user/`(`_components`, `_hooks`, `_lib/recipe-generation.ts`)에 둡니다. 바로 가기를 누르거나, 바깥을 누르거나, Esc를 누르거나, 화면을 떠나면 닫힙니다. `BottomBar`가 있으면 그 위에 뜹니다(`app/_lib/bottom-bar-inset.ts`의 `--bottom-bar-height`). 자리는 `app/globals.css`의 `--quick-action-fab-bottom`으로 정하고, 탭 화면마다 맨 아래 영역(냉장고 목록 칸, 영수증 목록, 저장한 레시피 영역, 장바구니 본문, 식단표 하루 시트)의 아래 여백을 `--quick-action-fab-clearance`(버튼 자리 + 닫힌 버튼 높이 1.8rem + 16px) 이상으로 둬서 끝까지 스크롤하면 마지막 줄이 버튼 위로 올라오게 합니다. 새 상단 탭 화면도 똑같이 해야 합니다. 버튼은 시트·모달·드로워가 열려 있는 동안(`html[data-dialog-open]`)과 화면이 숨겨 달라고 할 때(`useHideQuickActionFab`, 예: 레시피 홈의 생성 중 화면)는 숨습니다. 버튼은 리퀴드 글라스입니다(피그마 GLASS: 굴절 0.8, 깊이 10, 빛 -45° 0.8, 분산 0.5, 흐림 없음). 이벤트 명세에 항목이 없어 분석 이벤트는 보내지 않습니다.
- **식단표 불러오는 중(p5)**: 식단표를 한 번이라도 만들었는지(`hasAnyMealPlan`, API 39)는 달력이 와야 압니다. 받는 동안에는 이 기기에서 마지막으로 본 값(`app/user/meal-plan/calendar/_lib/meal-plan-presence.ts`, localStorage `remake.hasMealPlan`, true/false만)을 따릅니다. true면 달력 스켈레톤, false면 바로 빈 화면(p5-빈 리스트), 기록이 없으면(처음 들어옴·새 기기) 또는 서버가 미리 그리는 화면이면 바탕만 보입니다. 식단표가 없는데 달력 스켈레톤이 잠깐 보였다가 빈 화면으로 바뀌는 깜빡임을 막으려는 것입니다. 틀려도 기다리는 동안의 모양만 어긋나고, 응답이 화면을 정하고 기록도 고칩니다. 빈 화면은 응답 전후로 같은 컴포넌트이고, 그림은 다 받은 뒤 아래에서 위로 한 번 올라옵니다(움직임 줄이기 설정이면 움직이지 않음). 빈 화면은 E56을 `has_plan: false`로 보내고 API 40은 더 부르지 않습니다. `/dev/p5/calendar-loading`은 `calendarSkeleton`을 넘겨 늘 달력 스켈레톤을 그립니다. 화면은 `?mealPlanId=`를 브라우저에서 읽어(`MealPlanFromQuery`) HTML이 정적입니다. 서버가 캐시하고, 뒤로 가면 bfcache에서 살아나며, 탭을 눌러 올 때 서버 왕복이 없습니다. 페이지를 새로 열면 `app/user/meal-plan/calendar/_lib/early-meal-plan.ts`가 `app/_providers/app-providers.tsx`를 읽을 때, 즉 하이드레이션 전에 이번 달 API 39와 오늘 API 40을 함께 시작합니다. 그래서 하루 식단 시트가 달력을 기다린 뒤 자기 왕복을 또 기다리지 않습니다. `?mealPlanId=`가 있으면 API 39만 시작하고(날짜는 달력에서 정해짐), 이 기기에서 마지막으로 식단표가 없다고 봤으면 API 40은 부르지 않습니다.
- **커스텀 생성 후 뒤로 가기(#740)**: 레시피 홈 링크는 `from=recipe-home`을 표시합니다. 생성 성공 시 커스텀 선택 화면을 앞으로 가는 전환으로 결과 화면으로 교체합니다. 다른 경로에서 들어왔으면 숫자 `customResult`를 붙인 레시피 홈으로 선택 화면을 교체하고, `CustomRecipeResultRedirect`가 먼저 파라미터 없는 홈 주소로 교체한 뒤 결과 화면을 추가합니다. 최종 기록은 `[홈, 결과]` 또는 `[진입 화면, 홈, 결과]`입니다. 결과 화면은 `SubHeader backHref={RECIPE_HOME_PATH}`를 사용하고, 세션에 남는 레시피 생성 모드로 이동을 판단하지 않습니다. 생성 전 뒤로 가기와 취소는 기존 동작을 유지합니다.
- **저장하지 않은 생성 결과에서 나가기**: 생성 결과 화면(p4.1.3)이 저장하지 않은 상태로 사라지거나 숨겨지면 `useUnsavedLeaveNotice`(`app/user/recipe/results/[id]/_hooks`)가 다음 틱에 도착한 주소를 확인하고(StrictMode가 효과를 한 번 더 돌리기 때문), `app/user/_components/UnsavedRecipeSnackbar`(`app/user/layout.tsx`에 있음, 상태는 `app/user/_lib/unsaved-recipe-notice.ts`)에 도착한 화면 아래 "미저장 레시피는 3일 후 사라져요"와 "저장"을 5초 동안 띄우게 합니다. 아래 고정 영역이 있으면 그 위에 뜹니다. 요리 화면, 다른 결과 화면(다시 받기), `/user` 밖 주소, 이 브라우저 세션에서 이미 알린 레시피(sessionStorage, 스낵바를 실제로 띄울 때만 알린 것으로 남김)는 띄우지 않습니다. 화면이 사라질 때 북마크 저장·저장 취소 요청이 아직 진행 중이면 훅은 알림만 남기고, 스낵바가 `waitForRecipeSaveSettled`(`app/_api/recipes.ts`, API 34·35 요청에 키를 붙임)로 그 요청이 끝날 때까지 기다렸다가 레시피 상세 캐시가 `saved: false`일 때(저장 실패·저장 취소 성공)만 띄웁니다. "저장"은 화면을 옮겨도 요청이 끊기지 않도록 레이아웃에서 API 34를 부르고 토스트로 알립니다. 미리보기: `/dev/p4/result-leave`.
- **리퀴드 글라스**: 피그마 GLASS 이펙트가 있는 요소는 `app/_components/LiquidGlass`의 `useLiquidGlass(effect)`를 쓰고, 노드의 값을 `GlassEffect`(`app/_lib/liquid-glass.ts`: 굴절, 깊이, 분산, 빛 각도·세기, 흐림)로 그대로 옮깁니다. 크로뮴(TWA·크롬·엣지)은 요소 크기(`border-radius` 포함)에 맞춘 변위 지도와 SVG 필터를 `backdrop-filter: url()`로 걸어 가장자리 굴절·분산·흐림을 그리고, 사파리·파이어폭스는 흐림으로 대신합니다(`fallbackBlur`). 훅이 돌려주는 `layers`(빛 반사 테두리, 광택, 투명도 줄이기 덮개)는 요소의 첫 자식으로 넣고, 요소에는 `position`과 `border-radius`가 있어야 합니다. 채우기 색·그림자는 요소 CSS에 두고 `backdrop-filter`는 훅이 정합니다. 쓰는 곳: 빠른 사용 버튼, 레시피 홈 생성 카드의 화살표(6589:7023·6589:7030, 이전 5782:3870), 영수증 촬영 카드(5782:3015), 냉장고 요약 숫자 카드 `ExpirySummary`(5784:6227).
- **에러**: 메시지와 동작은 `message`가 아니라 `code`([`docs/agent/spec/errors.md`](../agent/spec/errors.md), 영문)로 정합니다. 모르는 코드는 `INTERNAL_ERROR` 화면으로 처리합니다. `traceId`는 "문의하기" 상세에만 보여 주고 주 메시지로 쓰지 않습니다.
- **표기 형식**: API는 날짜를 `2026-11-19`, 시각을 `+09:00`이 붙은 ISO 8601, 금액을 원 단위 정수로 보냅니다. 날짜와 금액은 `app/_lib/format.ts`의 공통 함수(`@/lib/dayjs` 기반)로만, 정책정의서의 표기 형식대로 표시합니다. 사용자에게 보이는 문구는 한국어입니다.

## 11. 이벤트 트래킹

계약: [`docs/agent/spec/events.md`](../agent/spec/events.md)(영문). 백엔드 쪽: [`backend-convention.md`](backend-convention.md) §이벤트 발행.

- `app/_lib/events/`의 공용 트래커 하나를 씁니다(`@/lib/events`에서 가져옴). 컴포넌트에서 `POST /api/v1/user/events`를 직접 부르지 않습니다.
- API: `track(eventName, properties)`. `app/_lib/events/catalog.ts`가 CLIENT 이벤트 45개와 이벤트별 허용 속성을 타입으로 정해 두어서, 이름이나 키가 틀리면 `pnpm typecheck`에서 걸립니다. 트래커가 `clientEventId`(이벤트마다 만든 무작위 id, `app/_lib/events/session.ts`의 `randomId()`), `screen`, `sessionId`(30분 동안 이벤트가 없으면 새 세션, 같은 파일), `occurredAt`(KST ISO 8601, `+09:00`)을 붙입니다.
- 큐: 이벤트는 탭 저장소(`sessionStorage`, 최대 500개, 넘치면 오래된 것부터 버림)의 큐에서 기다립니다. 그래서 로그인 전 이벤트가 소셜 로그인으로 다른 사이트에 다녀와도 남습니다. 트래커는 한 번에 최대 50개씩, 30초마다, 큐가 50개가 될 때, `visibilitychange`/`pagehide` 때(`keepalive`), 로그아웃 때 보냅니다. 로그아웃은 API 3을 부르기 전에 `await flushEvents("logout")`로 큐를 모두 보냅니다. 묶음은 `send`가 `sent`나 `drop`을 돌려준 뒤에만 큐에서 뺍니다(`keepalive`도 같음). 페이지를 떠날 때 보낸 묶음은 응답을 받지 못해 큐에 남고 다음 페이지가 다시 보내지만, 서버가 회원별로 같은 `clientEventId`를 한 번만 저장하므로 행이 겹치지 않습니다. 응답 전에 큐에서 먼저 빼지 않습니다. 로그인 전 401이나 나가지 못한 요청이 사라집니다.
- 전송은 `setEventTransport`로 끼운 `EventTransport`가 합니다. `isReady()`가 false면 큐에 그대로 둡니다. `send`는 `sent`·`drop`·`keep` 중 하나를 돌려주고, 던지면 `keep`으로 봅니다. 아래 공통 헤더를 보내야 하므로 `navigator.sendBeacon` 대신 `keepalive`를 켠 `fetch`를 씁니다.
- 실제 어댑터는 `createApiTransport`(`app/_lib/events/api-transport.ts`, #332)입니다. 공용 클라이언트로 API 56(`POST /api/v1/user/events`, 한 번에 최대 50개)을 부르되 `createApiFetch(10_000, { reportAuthFailure: false })`를 씁니다. 그래서 액세스 만료면 refresh는 한 번 하지만, 이 요청은 로그인 풀림 처리를 어느 경우에도 부르지 않습니다. 로그인이 없을 때(`UNAUTHORIZED`)도, refresh까지 401일 때도 마찬가지입니다. refresh 실패는 같은 refresh를 기다린 일반 요청(`reportAuthFailure` 기본 true)이 있을 때만 그 refresh에서 한 번 알립니다. 결과별로 202 → `sent`(`rejected` 수는 개발 서버에서만 경고), 401 → `keep`하고 60초 쉼(로그인 전 이벤트는 큐에 남았다가 로그인 뒤 그 회원으로 보냄), 429·5xx·응답 없음 → `keep`하고 30초 → 1분 → 2분 → 5분 쉬며 5번 이어지면 그 묶음은 버림, 오프라인(`navigator.onLine` false 또는 `NETWORK_OFFLINE`) → 실패로 세지 않고 `keep`, 그 밖 4xx(400 `INVALID_INPUT`, 413 `EVENT_BATCH_TOO_LARGE`, 403) → `drop`입니다. `app/_providers/event-tracking.tsx`는 MSW 모드(`NEXT_PUBLIC_API_MOCKING=true`)에서만 `createMockTransport`(콘솔 출력, `localStorage.setItem("remake.events.mockFail", "1")`이면 실패)를 쓰고, 그 밖에는 모든 환경에서 실제 어댑터를 씁니다.
- 이벤트 정의서에서 출처가 CLIENT인 이벤트만 보냅니다. SERVER 이벤트는 백엔드가 발행하고, 같은 행동을 양쪽에서 기록하지 않습니다.
- 트래킹 실패는 조용히 넘깁니다. 토스트를 띄우지 않고, 재시도는 작은 횟수까지만 합니다(전송 어댑터가 정함).
- 속성에 개인정보나 자유 텍스트를 넣지 않습니다. 코드, 개수, 참거짓(`category_code`, `item_count`)을 보냅니다. 속성은 평평하게, 25개 이하로 둡니다. 트래커는 큐에 넣기 전에 모르는 이벤트 이름·키, null 값, 코드 모양이 아닌 문자열(`^[A-Za-z0-9][A-Za-z0-9_.-]{0,63}$`)을 뺍니다.
- 화면 코드: 이벤트 정의서 화면 코드 탭의 41개를 `app/_lib/events/screens.ts`에 상수로 두고, 같은 파일에서 라우트 29개를 화면 코드에 연결합니다.
- `screen_viewed`·`app_opened`: `app/_providers/event-tracking.tsx`(`AppProviders`가 페이지보다 먼저 그림)가 `app_opened`를 탭마다 한 번, `screen_viewed`를 주소가 바뀔 때 보냅니다. 주소가 없는 화면(모달·시트, `logout_modal`·`shared_report`·`receipt_loading` 같은 화면 안 상태)은 `app/_hooks/useScreen.ts`의 `useScreen(code, isOpen)`을 부릅니다. 열릴 때 `screen_viewed`를 보내고, 열려 있는 동안 그 코드를 지금 화면으로 둡니다. 페이지에서 `trackScreenView`를 직접 부르지 않습니다.
- `error_shown`: 화면에 오류(토스트·오류 화면)를 보였을 때 `trackErrorShown(error)`를 부릅니다. `ApiError`나 오류 code 문자열을 받습니다.
- 공통 헤더: `app/_api/fetch.ts`가 모든 API 요청에 `X-Client-Platform`(`TWA`/`PWA`/`WEB`), `X-App-Version`(`package.json` version, `next.config.ts`가 빌드 때 넣음), `X-Screen`(지금 화면 코드)을 붙입니다.

## 12. 성능

- 이미지: `next/image`를 씁니다(sharp는 Next가 설치). `sizes`를 꼭 지정하고, `priority`는 첫 화면의 큰 이미지에만 붙입니다. 외부 이미지 주소는 `images.remotePatterns`에 등록합니다. 사용자가 올리는 사진(영수증·조리 사진)은 업로드 전에 줄입니다.
- 첫 화면에 보이지 않는 코드(모달, 바텀시트 내용, 코치 마크, 버튼으로 시작하는 흐름, 차트)는 `next/dynamic`(또는 `import()`)으로 불러옵니다. 배포로 사라진 조각 때문에 오류 화면이 뜨지 않고 페이지를 한 번 새로고침하도록, `next/dynamic`의 불러오기 함수는 `reloadOnImportError`(`app/_lib/lazy-import.ts`)로 감쌉니다.
- 데이터는 브라우저에서 받으므로 화면이 쿼리 대기 중에 직접 `Skeleton`을 그립니다. 라우트 `loading.tsx`와 `error.tsx`는 그 구간에 따로 필요할 때만 둡니다(지금 관리자 라우트 두 곳). 최상위 `app/error.tsx`는 처음 불러오기 시간 초과에는 타임아웃 화면을, 그 밖의 그리기 오류에는 다시 시도 안내를 보입니다(§5 에러). 전역 `not-found.tsx`는 하나 둡니다. 요청 시점 값(`usePathname`, `useSearchParams`)을 읽는 컴포넌트는 `Suspense`로 감쌉니다.
- `<Link>` 미리 받기는 기본값으로 둡니다. `prefetch={false}`는 잘 쓰지 않고 평소 흐름 밖에 있는 링크에만 쓰고, 미리 받기를 바꾸기 전에 잽니다.
- 긴 목록: 서버 페이지(`useInfiniteQuery` + `LoadMore`)를 쓰거나, 서버가 한 번에 주는 목록은 50줄씩 나눠 그립니다(#561). 가상화는 새 의존성이 필요하니 먼저 물어봅니다.
- 입력한 검색어는 `useDebounce`를 거칩니다(§5). 시간 기반 스로틀 대신 `IntersectionObserver` / `ResizeObserver`와 `requestAnimationFrame`을 씁니다.
- 전체 규칙, 예시, 리뷰 체크리스트: [frontend-performance](./frontend-performance.md).
- 번들 크기: `pnpm next analyze`(Turbopack 번들 분석기, Next 16.1 이상). `@next/bundle-analyzer`는 webpack 빌드에서만 동작합니다.

## 숨김 공유 글 접근 연동 (#465, API #464 / PR #476)

- 기존 공유 상세·수정 경로와 EmptyState/SubHeader/SmallButton을 재사용해요. 별도 내 공유 글 화면·전용 진입점·새 알림/라우트는 추가하지 않아요. 내 공유 글은 레시피 탭 저장 목록의 "공유한 글"에서 보여 줘요(#323).
- 작성자 HIDDEN은 403 FORBIDDEN 및 details의 status=HIDDEN, canEdit=false, canDelete=false로 구분해요. 서버 문구나 작성자 ID로 추정하지 않으며 일반 FORBIDDEN을 숨김으로 처리하지 않아요. 안내만 표시하고 제목·사진·본문·수정/삭제/저장/신고 조작을 표시하지 않아요. 타인의 404에는 숨김 상태를 알려 주지 않아요.
- 작성자 메뉴의 수정 항목과 수정 경로는 canEdit를 사용하고, 삭제는 canDelete를 별도로 사용해요. 제재 중 공개 글 삭제는 유지하며 수정만 막아요. 제목·사진 수정 PATCH는 #455/PR #459로 병합됐고 FE 삭제·수정 연동은 #299로 연결했어요.
- 공유 상세는 staleTime=0, gcTime=0, refetchOnMount=always와 no-store 요청을 사용해요. 재진입·권한 재확인 중 이전 성공 내용을 그리지 않고, 숨김/접근 불가 응답은 원문이 없는 상태로 캐시해요. 공개 랭킹/TOP 3 캐시에서 해당 행·사진을 즉시 제거하고 목록을 무효화해요. 원본·타인 저장/즐겨찾기·장바구니 캐시는 제거하지 않아요. 기존 사진 API는 no-store이며 화면에서 더 이상 요청하지 않아요.
- 수정 화면에서 접근이 거절되면 폼을 해제해 임시 사진 URL과 진행 중 사진 처리 결과를 버려요. 30일 정리 후에도 작성자 안내는 같고 탈퇴·제재 종료를 자동 복원으로 해석하지 않아요.
- OpenAPI 스키마는 병합된 #476·#459를 포함한 로컬 서버의 /v3/api-docs로 pnpm gen:api를 실행해 갱신해요. 스키마 재생성과 공개 글 삭제·수정 요청 연결은 #299로 완료했어요. 기존 #465 FE 구현으로 정책을 활성화하지 않았어요. #473에서 아래 포트폴리오 테스트 합의에 따라 공개 약관과 BE 활성화 설정을 준비하며 실제 배포는 별도로 확인해요.

## 포트폴리오 테스트 약관·정책 적용 (#473)

- 작업 요청자가 2026-12-02 운영자와의 구두 협의를 전달했어요. #463 개정안을 포트폴리오 테스트 기준으로 적용하고 약관·처리방침 문서 시행일은 배포일인 2026-12-02로 정해요. 작성자 제한·30일 정리는 `restrictions-effective-on: 2027-01-01`과 공개 개정 고지(30일 전)로 맞춰요. 노션은 작업 요청자가 별도로 갱신해요.
- 공개 약관 페이지는 기존 TERMS_OF_SERVICE·PRIVACY_POLICY export를 유지하면서 숨김 글 제한·30일 보관 문구를 표시해요. 라우트나 동의 UI는 추가하지 않아요. BE application.yml에서 정책을 활성화하며 배포 전 호환 버전과 최초 숨김 시각을 확인해요.

### 인기순 저장 0건 글 노출(#567)

인기순은 순위가 있는 TOP 100 뒤에 저장 0건 공개 글을 최신순으로 표시하며 rank/rankChange는 null(“—”)이에요. 서버 순서를 유지하고 순위/무순위 구간의 nextCursor를 따라가며 100위에서 임의 종료하거나 프론트에서 순위를 매기지 않아요. TOP 3와 보상은 유효 저장 기준을 유지해요. 빈 목록은 “표시할 공유 레시피가 없어요”, 빈 TOP 3는 “이번 주 순위에 오른 레시피가 아직 없어요”로 표시해요. 두 구간 모두 기존 LoadMore와 상세 링크를 사용해요.

## 레시피 공유하기 코치 마크 (#703, #726)

2026-12-09 사용자 결정: 모든 계정의 생성 결과에서 북마크와 직접 저장·저장 취소 동작을 유지합니다. 생성·저장 콜백에서 안내를 요청하거나 스낵바를 추가하지 않습니다. 대상 사용자가 본인 소유이며 저장·공유 가능한 레시피를 기존 상세 경로(`detailOrigin: saved`, 식단표 칸 없음)로 열 때 한 번 안내합니다. 이전에 저장한 레시피도 대상이며 신규 생성은 필요하지 않습니다. 본인 소유와 현재 공유 가능 여부는 서버의 `shareable` 값으로 판별합니다. 공유 상세와 식단표 진입 경로는 제외합니다. 일반 상세 메뉴 동작과 공유 정책은 변경하지 않습니다.

`GET/PATCH /api/v1/user/profile`은 사용자별 클라이언트 상태 구분을 위한 내부 `userId`를 반환하며 제공자 ID나 인증 정보는 노출하지 않습니다. `app/_lib/recipe-share-coach-mark.ts`에서 노출 대상(유효한 내부 회원 ID가 있는 전체 로그인 사용자, 제공자와 무관), 대기 중인 상세 안내 요청, 단일 표시 소유자, 독립 localStorage 기록 `remake:recipe-share-coach:v1:user:<userId>`를 분리합니다. 상세 훅은 최신 저장·공유 가능 데이터, 진행 중인 변경 요청·재생·다른 모달·코치 마크 종료를 기다립니다. 보이는 문서에서 실제 메뉴·시트를 측정하고 그린 뒤에만 이력을 기록합니다. 상세를 떠나면 미표시 요청은 버립니다. 신규 분석 이벤트는 없습니다.

필요할 때 불러오는 `RecipeShareCoachSheet`는 기존 `BottomSheet`, `SheetHeader`, `OptionItem`, `Button`과 모달 생명주기를 재사용합니다. 일반 메뉴의 `SelectSheet`는 그대로 유지합니다. `RecipeShareCoach`는 리사이즈·스크롤·글꼴 준비 시 실제 메뉴 앵커·시트·설명 영역을 측정합니다. 공유 연결선은 측정된 설명 아래에 간격을 두고 시작해 문구를 관통하지 않습니다. 안내와 시트를 같은 포털에 두어 모달 충돌을 방지합니다. 안내 중에는 동작을 비활성화하고 확인·닫기·Esc/뒤로·딤 클릭은 안내와 시트를 함께 닫으며 메뉴로 포커스를 돌립니다. 미리보기는 `/dev/p4/detail-share-coach`이며 이력을 쓰지 않습니다. Figma는 `6574:8026`(코치 마크 ui)입니다.

확정 문구: “메뉴 열기” / “더보기 버튼을 눌러 메뉴를 열 수 있어요”; “공유하기” / “요리 사진과 함께\n레시피를 공유할 수 있어요”.

브라우저 저장은 로그아웃·재로그인 후에도 유지되지만 데이터 삭제·기기 변경에는 유지되지 않습니다. 서버 영속화는 API 합의가 필요한 추후 변경이며 이번 적용은 계정 전체에서 단 한 번을 보장하지 않습니다. `RECIPE_SHARE_COACH_AUDIENCE`는 `all`입니다(#726). 저장 키 버전과 기존 tester10을 포함한 노출 이력은 유지합니다. [수동 QA와 사용자별 초기화 방법](qa/recipe-share-coach-mark.md)을 참고하세요.
