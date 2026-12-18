# REMAKE 백엔드 코드 컨벤션

> 에이전트용 영문판: [`docs/agent/backend-convention.md`](../agent/backend-convention.md)

## 코드 스타일

- 테스트는 [백엔드 테스트 문서](backend-testing.md)대로 씁니다(테스트 종류, 통합 테스트 부모 클래스, 시험용 시계).
- Java 코드와 JSON은 camelCase, DB는 snake_case로 씁니다.

## 폴더 구조

헥사고날 아키텍처로 만듭니다. 기능별로 묶고, 기능 폴더 안은 모두 같은 모양으로 둡니다.

```
com.remake
├── user / auth / subscription / ingredient / receipt / recipe / mealplan / cart / share / quota / notification / event / monitoring
│   ├── domain                  핵심 객체와 규칙 (Spring, JPA 모름)
│   ├── application
│   │   ├── port
│   │   │   ├── in              UseCase 인터페이스 (들어오는 입구)
│   │   │   └── out             Port 인터페이스 (나가는 출구)
│   │   └── service             UseCase 구현, 예외를 던지는 곳
│   └── adapter
│       ├── in
│       │   ├── web             Controller, Request/Response DTO
│       │   └── scheduler       예약 작업 (필요한 기능만)
│       └── out
│           ├── persistence     JPA Entity, Repository, Port 구현
│           └── ai / ocr / oauth / filestorage / mail / payment  외부 서비스 호출 (필요한 기능만)
│
└── global                      모든 기능이 같이 쓰는 것
    ├── error                   ErrorCode, BusinessException, GlobalExceptionHandler
    ├── config                  Swagger, JPA, CORS, Clock, JSON 시각 표기, 외부 서비스 공통 설정
    ├── security                JWT 필터, Security 설정
    └── common                  BaseCreatedEntity, BaseTimeEntity, 중복 요청 방지 필터 같은 공통 클래스
```

기능 폴더와 테이블(ERD v4):

| 기능 폴더 | 테이블 |
|---|---|
| `user` | users, user_excluded_ingredients, account_deletion_requests |
| `auth` | refresh_tokens (test_satisfaction_scores, test_satisfaction_reviews, test_bug_reports는 #717부터 코드 없이 남긴 기록용 테이블) |
| `subscription` | subscriptions, subscription_payments |
| `ingredient` | ingredient_categories, ingredient_catalog, ingredient_volume_weights, ingredients, ingredient_logs |
| `receipt` | receipts, receipt_items |
| `recipe` | recipes, recipe_ingredients, recipe_steps, saved_recipes |
| `mealplan` | meal_plans, meal_plan_slots |
| `cart` | cart_items |
| `share` | shared_recipes, shared_recipe_reports, shared_recipe_weekly_ranks, shared_recipe_photo_deletions, shared_ranking_snapshots, shared_ranking_snapshot_items, shared_recipe_hourly_rank_batches, shared_recipe_hourly_rank_items, user_sanctions(신고 처리) |
| `quota` | usage_logs, generation_quota_grants |
| `notification` | notifications |
| `event` | events |
| `monitoring` | 없음(자체 테이블 없음). 대시보드·지표·퍼널·이벤트 검색 등 운영 모니터링 기능. 타 기능의 `UseCase`로 집계합니다 |

지킬 것:

- 의존은 `adapter → application → domain` 한 방향입니다. `domain`에는 Spring, JPA 어노테이션을 쓰지 않습니다.
- Controller는 `UseCase` 인터페이스만 부릅니다.
- Service는 자기 기능의 `Port` 인터페이스와 다른 기능의 `UseCase` 인터페이스만 부릅니다.
- 공통 클래스는 JPA Entity만 상속합니다. domain 객체는 상속하지 않습니다.
  - 값이 수정되는 테이블(users, subscriptions, ingredients, meal_plans, meal_plan_slots, cart_items, shared_recipes)은 `BaseTimeEntity`(`created_at` + `updated_at`)를 상속합니다. 확정한 영수증은 수정하지 않으므로 `receipts`, `receipt_items`는 `BaseCreatedEntity`를 상속합니다.
  - 나머지 JPA 엔티티는 아래 예외를 제외하고 `BaseCreatedEntity`(`created_at`)를 상속합니다.
  - 연결 테이블, 기준 데이터, `events`는 상속하지 않습니다. 내부 JDBC 랭킹 스냅샷(#398)도 둘 다 상속하지 않으며, 세션은 Clock 기준 `created_at`을 직접 저장하고 불변 스냅샷 항목에는 감사 컬럼이 없습니다. 일별 집계 테이블은 없습니다.

### 다른 기능의 데이터 쓰기

- 다른 기능의 데이터가 필요하면 그 기능의 `UseCase`(port/in)를 부릅니다. 다른 기능의 `Port`(port/out)나 adapter, Repository는 쓰지 않습니다.
- 다른 기능의 데이터는 domain 객체와 JPA Entity 모두 `Long ingredientId`처럼 ID만 가집니다. 다른 기능의 Entity와 JPA 연관관계(`@ManyToOne` 등)를 맺지 않습니다. DB의 외래 키는 그대로 둡니다.
- 다른 기능의 domain enum(`ingredient/domain`의 `IngredientUnit`, `StorageLocation` 같은 고정 값 목록)은 그대로 가져다 씁니다. `UseCase` 규칙은 데이터를 읽고 쓸 때의 규칙이고, 값 타입에는 해당하지 않습니다. enum은 그 값을 정하는 기능에 두고 `global`로 옮기지 않습니다.
- 같은 기능 안에서는 객체로 묶고 JPA 연관관계를 써도 됩니다. 예: `Recipe`와 `RecipeStep`.

### 패키지 경계 (`global/security` · `auth` · `user` · `monitoring`)

최상위 패키지는 사용자 역할(`admin`, `user`)이 아니라 비즈니스 기능(도메인) 기준으로 나눕니다. 따라서 어드민 전용 API도 별도 역할 패키지에 몰아넣지 않고 해당 도메인에 둡니다. 신고·주간 보상은 `share`, 회원 관리는 `user`, 운영 지표는 `monitoring`입니다. 공통 보안 인프라, 로그인 수명주기, 회원·계정 정보, 운영 지표 집계의 경계를 아래와 같이 구분합니다.

| 패키지 | 담당 범위 | 두지 않는 것 |
|---|---|---|
| `global/security` | HTTP 진입 계층의 공통 보안 인프라: Spring Security 설정, JWT 파싱·검증 필터, 계정 정지 차단 필터, `/public` · `/user` · `/admin` 경로 인가 | 도메인 비즈니스 규칙, 토큰 영속화 |
| `auth` | 로그인과 토큰 수명주기: 소셜 OAuth 로그인, 액세스/리프레시 토큰 발급·갱신·로그아웃 | 회원 프로필 설정, 계정 탈퇴 |
| `user` | 일반 사용자 역할 패키지가 아니라 `users` 테이블을 소유한 회원·계정·프로필 도메인: 회원 프로필, 설정, 온보딩, 제외 알레르기, 계정 탈퇴(이메일 인증·소셜 연결 끊기), 회원 조회/관리 `UseCase`(회원 데이터에 직접 붙는 어드민 회원 API 포함) | 소셜 로그인 흐름, 다중 도메인 운영 집계 |
| `monitoring` | 운영 모니터링(대시보드·지표·퍼널·이벤트 검색). 여러 도메인의 `UseCase`(신고 `share`, 보상 횟수 `quota`, 이벤트 `event`, 회원 `user`)를 조합해 운영 지표를 집계합니다. 자체 테이블 없음 | 다른 기능의 Repository 직접 참조 |

중복 네이밍 방지 기준:

- Spring Bean·OpenAPI 전역 스키마 이름이 충돌할 수 있는 범용 이름(`Controller`, `Service`, `PersistenceAdapter` 등)에는 도메인 식별자를 붙입니다. 예: `MonitoringController`, `MonitoringService`.
- 이미 의미가 고유한 도메인 객체나 DTO(`TimeRange`, `DashboardResponse`, `FunnelsResponse` 등) 앞에는 패키지명이나 역할명(`Admin` 등)을 기계적으로 중복해 붙이지 않습니다.
- DTO 이름을 바꿨지만 공개 OpenAPI 스키마 이름은 유지해야 하면 `@Schema(name = "...")`로 고정합니다.

`.gitkeep` 규칙:

- `.gitkeep`은 실제로 비어 있는 자리표시 폴더에만 두고, `.java` 파일이 생기면 불필요한 `.gitkeep`은 삭제합니다.

### 필요한 기능만 만드는 폴더

`adapter/in/web`과 `adapter/out/persistence` 말고 다른 연결이 필요하면, 그 기능을 맡은 사람이 필요할 때 아래 이름으로 폴더를 만듭니다.

| 연결 대상 | 위치 | 예 |
|---|---|---|
| 정해진 시각에 저절로 도는 작업 | `adapter/in/scheduler` | 임박 알림 만들기, 영수증 정리, 금주의 레시피 보상 |
| AI (레시피·식단표 생성, 카테고리 추정) | `adapter/out/ai` | `recipe/adapter/out/ai` |
| 음성 합성 TTS (조리 단계 읽어 주기, Typecast) | `adapter/out/tts` | `recipe/adapter/out/tts` |
| 앱이 켜질 때 읽는 데이터 파일 (식약처 조합 검사, #288) | `adapter/out/mfds` | `mealplan/adapter/out/mfds` |
| OCR (영수증 글자 읽기) | `adapter/out/ocr` | `receipt/adapter/out/ocr` |
| 소셜 로그인 | `adapter/out/oauth` | `auth/adapter/out/oauth` |
| 파일 저장 (영수증 사진, 조리 사진) | `adapter/out/filestorage` | `receipt/adapter/out/filestorage` |
| 소셜 연결 끊기 (카카오 unlink / 네이버 delete) | `adapter/out/oauth` | `user/adapter/out/oauth` |
| 메일 발송 (카카오·구글 계정 삭제 인증번호) | `adapter/out/mail` | `user/adapter/out/mail` |
| 결제 (토스 billingKey 발급·자동결제) | `adapter/out/payment` | `subscription/adapter/out/payment` |

- 스케줄러는 Controller처럼 `UseCase`만 부릅니다. 두 번 돌아도 결과가 같게 만들고, 동시에 도는 중복은 DB 유니크 키로 막습니다.
- Service는 외부 서비스를 직접 부르지 않고 `port/out` 인터페이스만 부릅니다. 외부 서비스 호출 코드는 위 adapter 폴더에서 그 인터페이스를 구현합니다.
- 여러 기능이 같이 쓰는 외부 서비스 설정(API 키, HTTP 클라이언트)은 `global/config`에 하나만 둡니다.
- 표에 없는 연결이 필요하면 이름을 정해서 이 표에 먼저 추가합니다.
- 파일 저장 폴더는 `storage`가 아니라 `filestorage`입니다. `storage`는 재료의 보관 위치(냉장·냉동·실온)를 뜻하는 단어라 겹치지 않게 합니다.

### 클래스 이름 예시 (재료 기능)

| 위치 | 이름 |
|---|---|
| domain | `Ingredient` |
| port/in | `CreateIngredientUseCase`, `GetIngredientsUseCase` |
| port/out | `LoadIngredientPort`, `SaveIngredientPort` |
| service | `IngredientService` |
| adapter/in/web | `IngredientController`, `IngredientCreateRequest`, `IngredientResponse` |
| adapter/out/persistence | `IngredientJpaEntity`, `IngredientJpaRepository`, `IngredientPersistenceAdapter` |

## DB와 엔티티

테이블 구조는 [ERD·테이블 정의서](erd.md)를 따릅니다.

- **테이블은 Flyway로만 만들고 바꿉니다.** 엔티티를 추가하거나 바꾸면 같은 PR에 `backend/src/main/resources/db/migration/V<번호>__<설명>.sql`을 넣습니다. JPA는 로컬과 운영 모두 `validate`(검사만)라서 SQL을 빠뜨리면 앱이 뜨지 않습니다.
  - 번호는 dev의 마지막 번호 다음 숫자를 씁니다. 다른 PR이 먼저 머지돼서 번호가 겹치면, 머지 전에 내 파일 번호를 올립니다.
  - 이미 dev에 머지된 마이그레이션 파일은 고치지 않습니다. 바꿀 것이 있으면 새 번호 파일을 추가합니다.
  - Backend CI가 이 두 규칙을 최신 dev와 비교해 검사합니다([마이그레이션 검사](ci.md#마이그레이션-검사)). dev에 마이그레이션이 들어오면 마이그레이션을 추가한 열린 PR의 이 검사가 자동으로 다시 돌아서, 번호가 이미 쓰인 PR은 빨간색이 됩니다. 확실하지 않으면 머지 직전에 Backend CI를 직접 다시 실행합니다.
  - 배포 중에는 이전 버전 앱과 새 버전 앱이 같은 DB를 잠시 같이 씁니다. 컬럼 이름 변경이나 삭제처럼 이전 버전을 깨는 변경은 단계를 나눠서 합니다(자세한 내용은 [배포 문서](deployment.md)).
- **타입**: 수량은 `numeric(10,3)` ↔ `BigDecimal`, 금액은 `bigint` ↔ `Long`(원 단위), 시각은 `timestamp` ↔ `LocalDateTime`(한국 시간), JSON은 `jsonb`.
- **정해진 값 목록**(상태, 종류, 단위 등)은 Java enum으로 만들고 `@Enumerated(EnumType.STRING)`으로 저장합니다. 순서 번호(`ORDINAL`)로 저장하지 않습니다.
- **현재 시각은 주입받은 `Clock`으로만 읽습니다.** `LocalDateTime.now()`나 `LocalDate.now(zone)`처럼 `Clock` 없이 부르는 `now()`, 컬럼의 `DEFAULT now()`, 쿼리 안의 `now()`는 쓰지 않습니다. 생성·수정 시각은 공통 클래스가 JPA 감사로 넣습니다. 운영 코드나 마이그레이션 SQL이 이 규칙을 어기면 `ClockUsageTest`가 빌드를 실패시킵니다.

## 용어

코드, DB, API에서 같은 단어를 씁니다.

| 화면의 말 | 코드의 단어 |
|---|---|
| 회원 | `user` |
| 재료 | `ingredient` |
| 재료 사전 | `ingredientCatalog` |
| 제외 재료(알레르기) | `excludedIngredient` |
| 소비기한 | `expirationDate` |
| 보관 위치 | `storage` |
| 수량 / 단위 | `amount` / `unit` |
| 영수증 | `receipt` |
| 레시피 | `recipe` |
| 요리했어요 | `cook` (`CookRecipeUseCase`, `POST /user/recipes/{id}/cook`). `recipe_cook_logs` 테이블은 없음. 차감은 `ingredient_logs`(`USED`), 완료는 `cook_completed` 이벤트, 오늘 식단 칸은 `cooked_at` |
| 식단표 / 식단 칸 | `mealPlan` / `mealPlanSlot` |
| 장바구니 | `cart` |
| 공유 레시피 | `sharedRecipe` |
| 생성 횟수 | `quota` |
| 알림 | `notification` |

## API 주소

- 모든 Controller 주소는 `/api/v1/{호출자}/{자원}`으로 시작하고, Controller에 직접 씁니다. 예: `@RequestMapping("/api/v1/user/ingredients")`
  - `public`: 로그인 전에 부르는 API(소셜 로그인, 토큰 재발급)
  - `user`: 로그인한 사용자. 대부분의 API. 토큰 주인의 데이터만 다룹니다
  - `admin`: 어드민(role=ADMIN)
- 자원은 복수형 케밥케이스로 씁니다(`saved-recipes`, `cart-items`). 동작은 자원 뒤에 동사로 붙입니다(`/recipes/generate`, `/receipts/scan`). 경로에 `me`를 쓰지 않습니다(`/users/me`가 아니라 `/user/profile`). 전체 API 목록은 [`spec/api-summary.md`](../agent/spec/api-summary.md)(영문)에 있습니다.
- 운영 서버는 `/api/`로 시작하는 요청만 백엔드로 보내고 나머지는 프론트로 보냅니다. 이 규칙을 어기면 로컬에서는 동작하지만 운영에서는 404가 납니다.
- `server.servlet.context-path`나 전역 경로 설정(`addPathPrefix`)으로 앞부분을 붙이지 않습니다. `context-path`는 헬스체크 주소(`/actuator/health/readiness`)까지 바꿔서 배포가 실패하고, 전역 설정은 Controller에 `/api`를 또 쓰면 `/api/api/...`가 됩니다.
- Security 설정의 `requestMatchers`에도 전체 주소를 씁니다.
  - `/api/v1/public/**`, `/actuator/health/**`: 인증 없이 허용. 헬스체크를 막으면 배포가 실패합니다.
  - `/api/v1/admin/**`: ADMIN만. 권한이 없으면 403.
  - 나머지 `/api/v1/**`: 로그인 필요.
- 로컬 개발에서는 프론트(`http://localhost:3000`)가 백엔드(`http://localhost:8080`)를 직접 부르므로 CORS를 열어 둡니다(`global/config/CorsConfig`, 허용 주소는 `remake.cors.allowed-origins`). 인증 쿠키를 보내려면 `allowCredentials(true)`와 정확한 출처 지정이 필요합니다. 허용 주소는 하나씩 적고(예: `http://localhost:3000`) `*`는 쓰지 않습니다. 운영은 같은 도메인이라 필요 없습니다.
- `/api/` 밖에 둬야 하는 주소(WebSocket, 파일 다운로드 등)가 필요하면 만들기 전에 배포 담당자에게 알립니다. 프록시 규칙을 추가해야 합니다.

## 응답과 에러

성공하면 Response DTO를 감싸지 않고 그대로 돌려줍니다. `ApiResponse`, `CommonResponse`처럼 성공 응답을 감싸는 클래스(`{ data, meta }` 등)는 만들지 않습니다. 성공과 실패는 HTTP 상태 코드로 구분합니다. 생성은 201, 본문 없는 삭제는 204, 접수만 하고 나중에 처리(이벤트 수집, 식단표 생성)는 202, 나머지 성공은 200입니다.

계속 늘어나는 목록은 아래 모양으로 페이징합니다(`?page=0&size=20`, `PageResponse.from(page, XxxResponse::from)`). 예외로 공유 랭킹(`GET /api/v1/user/shared-recipes/ranking`, #398 / PR #523)은 인기순에 스냅샷 cursor, 최신순에 공유 시각·ID cursor를 사용합니다. `cursor=&size=10`으로 시작한 뒤 `nextCursor`를 보내며, 다음 조회는 `page`나 `totalElements`가 아닌 `hasNext/nextCursor`로 판단합니다. cursor를 생략하면 기존 offset 호환을 유지합니다. 보관·공개 상태·재시작 동작은 [공유 가이드](guide/07_shared-cart.md)를 봅니다. 다른 목록은 offset을 유지합니다. 개수가 정해진 기준 데이터(재료 카테고리 등)는 페이징하지 않고 배열로 줍니다.

```json
{ "content": [], "page": 0, "size": 20, "totalElements": 0, "hasNext": false }
```

실패하면 모든 API가 아래 모양으로 돌려줍니다. `fieldErrors`(`{ field, message }` 항목)는 입력값 검증 실패(`INVALID_INPUT`)일 때만 넣습니다. `details`는 화면에 값이 더 필요할 때만 넣습니다. 예를 들어 `GENERATION_LIMIT_EXCEEDED`의 남은 횟수와 초기화 시각(`"details": { "remaining": 0, "resetsAt": "2026-11-21T00:00:00+09:00" }`)입니다. `fieldErrors`에 값이 없으면 필드를 빼지 않고 `null`로 돌려주고, `details`에 값이 없으면 필드를 뺍니다(`@JsonInclude(NON_NULL)`). `details`는 `new BusinessException(ErrorCode.XXX, Map.of(...))`나 `new BusinessException(ErrorCode.XXX, message, Map.of(...))`로 넘기면 `GlobalExceptionHandler`가 응답에 그대로 담습니다. 에러 코드 목록은 [`spec/errors.md`](../agent/spec/errors.md)(영문)에 있습니다.

```json
{
  "code": "INGREDIENT_NOT_FOUND",
  "message": "재료를 찾을 수 없습니다.",
  "status": 404,
  "traceId": "a1b2c3d4",
  "fieldErrors": [{ "field": "amount", "message": "0보다 커야 합니다." }]
}
```

- 날짜는 `2026-12-21`, 시각은 `2026-11-15T09:00:00+09:00` 형식으로 줍니다. 금액은 원 단위 정수입니다.
  - DTO에는 `LocalDate`, `LocalDateTime`을 그대로 씁니다. `+09:00`은 `global/config/JacksonConfig`가 붙이므로 DTO에서 `OffsetDateTime`이나 문자열로 바꾸지 않습니다. 초 아래는 버립니다.
  - 요청으로 받은 시각은 다른 시간대(`Z` 등)면 한국 시간으로 바꾸고, 시간대가 없으면 한국 시간으로 봅니다.
- 필드 이름은 camelCase, enum 값은 이름 그대로(대문자 스네이크, `FRIDGE`, `USED`) 줍니다. 공유 저장 사본은 없습니다. DTO에도 enum 타입을 그대로 씁니다.
- 값이 없으면 필드를 빼지 않고 `null`을 줍니다.
- 도메인 객체나 JPA Entity를 그대로 응답으로 내보내지 않고 Response DTO로 바꿔서 줍니다.
- 프론트는 OpenAPI 문서로 API 클라이언트를 만듭니다(`pnpm gen:api`). Controller의 반환 타입을 DTO로 분명히 쓰고, `Object`나 `Map`으로 돌려주지 않습니다. 문서는 로컬 백엔드의 `/v3/api-docs`, 화면은 `/swagger-ui.html`입니다. 로그인이 필요한 API는 Swagger에 `@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)`로 쿠키 인증(OpenAPI `apiKey`, `in: cookie`, 이름 `ACCESS_TOKEN`)을 표시합니다(#42).
- 에러는 Service에서 `BusinessException(ErrorCode.XXX)`로 던지기만 합니다. 응답은 `global/error`의 `GlobalExceptionHandler`가 한 곳에서 만듭니다. Controller와 Service에서 try-catch로 에러 응답을 만들지 않습니다.
- 에러 코드는 `global/error/ErrorCode` 하나에 모읍니다. 이름은 API 정의서·에러 정의서의 코드와 같게 씁니다.
- 로그인이 필요함(401)과 권한 없음(403)은 Security 필터 단계에서 막혀 `GlobalExceptionHandler`를 거치지 않습니다. `global/security`의 `AuthenticationEntryPoint`(401)와 `AccessDeniedHandler`(403)에서도 같은 모양으로 응답합니다.
- 호출 제한(#444, QA COM-06): `RateLimitFilter`(`global/security`, `AuthCookieFilter` 바로 뒤)가 1분 고정 창으로 호출 수를 서버 메모리에서 세고, 넘으면 같은 에러 모양으로 `429 RATE_LIMITED`와 `Retry-After`(초)를 돌려줍니다. 한도는 `application.yml`의 `remake.rate-limit`입니다(환경 변수 없음): `/api/v1/public/**`는 IP당 20회, 로그인한 `/api/v1/user/**`·`/api/v1/admin/**`는 회원당 120회, AI·OCR 호출(레시피 생성·다시 받기, 식단 생성, 식단 칸 교체, 영수증 스캔)은 이와 따로 회원당 5회, 이벤트 전송(`POST /api/v1/user/events`)은 120회에 넣지 않고 따로 회원당 30회입니다(프론트 트래커는 최대 50개 묶음을 30초마다 보내 1분 2~3번이고, 429를 받으면 이벤트를 큐에 남겨 두었다가 30초 뒤부터 다시 보냅니다). `OPTIONS`와 `/api/` 밖 경로는 세지 않습니다. IP는 `request.getRemoteAddr()`입니다(운영은 `forward-headers-strategy: native`라 사용자 IP). 블루·그린 전환 중 두 슬롯이 몇십 초 같이 떠 있는 동안은 슬롯마다 따로 셉니다. AI나 OCR을 부르는 API를 새로 만들면 `RateLimitFilter.HEAVY_PATHS`에 경로를 추가합니다. 통합 테스트는 끄고(`application-test.yml`), `RateLimitApiTest`만 켭니다.
- 발급된 액세스 토큰의 계정 정지(#448 A): `AccountBanFilter`(`global/security`, `RateLimitFilter` 바로 뒤)가 인증된 요청마다 유효한 `ACCOUNT_BAN`을 보고, 같은 에러 모양으로 `403 ACCOUNT_SUSPENDED`를 돌려줍니다. `/api/v1/public/**`는 통째로 건너뛰어 정지 회원의 남은 액세스 쿠키가 다른 계정의 로그인·갱신을 막지 않게 합니다(그 엔드포인트의 정지 판정은 계속 `AuthService`). 허용 목록(인증은 유지): 로그아웃, 회원 탈퇴 코드·탈퇴, 구독 해지·환불, `DELETE /api/v1/user/shared-recipes/{id}`. `@Component`로 두지 않습니다(`RateLimitFilter`와 같은 이유). 제재 조회가 실패하면 `SecurityErrorWriter`로 `SERVICE_UNAVAILABLE`을 씁니다.
- 계정 정지 시 구독 종료(#547): 신고 처리(API 67)가 `ACCOUNT_BAN`을 저장하면 같은 트랜잭션에서 `EndSubscriptionForAccountBanUseCase`를 호출해 ACTIVE/CANCELED 구독을 ENDED로 바꾸고(`billing_key` 비움·`users.plan` BASIC) 7일·미사용 환불 자격만 판정합니다. 토스 취소와 E89/E88은 커밋 뒤(`@TransactionalEventListener(AFTER_COMMIT)`)에 돌려, 신고 처리가 롤백돼도 환불만 남지 않게 하고 advisory/`users` 잠금을 쥔 채 외부 HTTP를 기다리지 않습니다. 자격 있고 토스 성공 → E89만, 그 밖·토스 실패 → E88 `account_banned`(실패 시 수동 환불 로그). share 기능은 subscription UseCase만 호출하고 subscription Port는 쓰지 않습니다.
- 계정 정지 조회 캐시(#549): `CheckUserSanctionUseCase.isAccountSuspended`는 회원별 결과를 서버 메모리에 짧게 둡니다(`AccountBanStatusCache`, TTL 30초). 제재 `ends_at`도 같이 두어 TTL보다 먼저 해제를 반영합니다. 운영은 서버 1대(호출 제한과 같음). 블루·그린 전환 중에는 슬롯마다 따로 둡니다. 운영자가 `ACCOUNT_BAN`을 새로 저장한 뒤에는 커밋 시 `evictAccountBanCache`로 그 회원 항목을 지웁니다. `SHARE_BAN`은 이 캐시를 쓰지 않습니다. 통합 테스트는 DB truncate 뒤 회원 id가 다시 쓰이므로 `IntegrationTestSupport.cleanUp`에서 캐시를 비웁니다.
- 재료 사전 캐시(#620): `IngredientCatalogPersistenceAdapter`는 처음 쓸 때 `ingredient_catalog` 전체를 한 번 읽고, `LoadIngredientCatalogPort`의 모든 조회를 서버 메모리에서 돌려줍니다(`IngredientCatalogCache`, TTL 없음). 사전은 Flyway 마이그레이션으로만 바뀌고 배포하면 서버가 다시 뜨므로, 다음 조회에서 새 값을 읽습니다. 운영은 서버 1대이고, 블루·그린 전환 중에는 슬롯마다 따로 둡니다. 운영 중에 사전을 바꾸는 코드는 넣지 않습니다. 통합 테스트는 `IntegrationTestSupport.cleanUp`에서 캐시를 비웁니다. JDBC로 `ingredient_catalog`를 바꾸는 테스트는 바꾼 직후 `clearIngredientCatalogCache()`를 부릅니다.
- 재료 계량 환산표 캐시(#610): `IngredientVolumeWeightPersistenceAdapter`는 처음 쓸 때 `ingredient_volume_weights` 전체를 한 번 읽어 서버 메모리에 두고, TTL은 없습니다(이유는 사전 캐시와 같음). 배포하면 서버가 다시 뜨므로 다음 조회에서 새 마이그레이션 값을 읽습니다. 테스트는 이 표를 바꾸지 않습니다(기준 데이터).
- `Idempotency-Key` 헤더와 중복 요청 키 테이블은 없습니다. 등록·차감 같은 버튼은 프론트가 요청이 끝날 때까지 비활성으로 막습니다.
- 인증 방식은 [#42](https://github.com/likelion-backendschool-9th/REMAKE/issues/42)에서 A안으로 확정했습니다. 액세스(30분)·리프레시(14일) JWT를 모두 HttpOnly 쿠키(`Secure; SameSite=Lax`)로 둡니다. 토큰은 `Authorization` 헤더가 아니라 쿠키에서 읽습니다. 로그인·재발급 응답에는 `accessToken`을 넣지 않습니다.

### 예시 API

새 API는 재료 카테고리 목록(`GET /api/v1/user/ingredient-categories`)을 따라 만듭니다. 마이그레이션부터 테스트까지 한 벌이 다 있습니다.

| 위치 | 파일 |
|---|---|
| 마이그레이션 | `db/migration/V1__create_ingredient_categories.sql` |
| domain | `IngredientCategory`, `IngredientCategoryCode`, `StorageLocation`, `IngredientUnit` |
| port/in | `GetIngredientCategoriesUseCase` |
| port/out | `LoadIngredientCategoryPort` |
| service | `IngredientCategoryService` (없으면 `BusinessException(ErrorCode.INGREDIENT_CATEGORY_NOT_FOUND)`) |
| adapter/in/web | `IngredientCategoryController`, `IngredientCategoryResponse` |
| adapter/out/persistence | `IngredientCategoryJpaEntity`, `IngredientCategoryJpaRepository`, `IngredientCategoryPersistenceAdapter` |
| 테스트 | `src/test/.../ingredient/IngredientCategoryApiTest` |

## 데이터 접근과 요청 처리

- 모든 조회는 토큰 주인의 데이터로 한정합니다. 다른 사용자의 리소스는 403이 아니라 404(`*_NOT_FOUND`)로 응답해서 있는지 없는지 알리지 않습니다.
- 요청마다 `traceId`를 만들어 로그(MDC)에 넣고 에러 응답에도 담습니다. 스택 트레이스, SQL, 외부 서비스 에러 문구는 응답에 넣지 않습니다.
- 시간 제한: 일반 요청 10초, OCR 30초, AI 레시피 생성 60초(식단표 생성은 202로 바로 응답하고 서버 작업으로 만들며, 작업 제한은 접수부터 120초, `remake.meal-plan.job-timeout`, #122). 외부 서비스 시간 초과는 `OCR_TIMEOUT`·`AI_TIMEOUT`, 외부 서비스 오류는 `OCR_UPSTREAM_ERROR`·`AI_UPSTREAM_ERROR`로 바꿉니다.
- 비즈니스 규칙(횟수 제한, 단위, 소비기한 상태, 영수증 보관)은 [`spec/domain-rules.md`](../agent/spec/domain-rules.md)(영문)에, 테이블 단위 규칙(삭제, 보관)은 [ERD](erd.md)에 있습니다. `version` 컬럼과 낙관적 락은 없습니다.

## AI 생성

- LLM은 기능마다 자기 `port/out` 인터페이스로 부르고, 구현은 그 기능의 `adapter/out/ai`에 둡니다. 다른 기능의 AI 포트를 같이 쓰지 않습니다. 입력은 요청의 ID·enum과 DB 데이터(냉장고 재료, 제외 재료 코드)뿐입니다. **사용자가 입력한 글을 프롬프트에 넣지 않습니다.**
- 응답은 구조화된 JSON으로 받아 검증합니다: 스키마, 단위는 14개 코드 중 하나, 조리 단계가 비어 있지 않음. 검증에 실패하면 `AI_INVALID_RESPONSE`이고, 저장하지 않으며 횟수도 차감하지 않습니다.
- "레시피 재료 보충" 설정이 ON이면 냉장고에 없는 재료도 쓸 수 있습니다. OFF면 냉장고 재료로만 만들고, 양념을 뺀 재료가 2개 미만이면(소비기한 지난 재료 제외) AI를 부르지 않고 `NO_INGREDIENTS`입니다. 기준 2개는 레시피 영역 담당이 정한 값이고(정책에는 "너무 적으면"만 있음) `GenerationIngredients.MIN_MAIN_INGREDIENTS`에 있습니다. OFF면 AI 결과도 저장·차감 전에 다시 셉니다(`GenerationIngredients.usesEnoughWithoutSupplement`). 양념을 뺀 냉장고 재료를 서로 다른 것으로 2개 미만 썼으면 `NO_INGREDIENTS`이고 저장·차감하지 않습니다. 알레르기는 AI에 지시로만 가서, AI가 고른 재료를 빼면 남은 재료가 모자랄 수 있기 때문입니다(예: 돼지고기·감자 + PORK → 감자만). 생성과 다시 받기 모두 적용됩니다. AI에 보내는 제외(알레르기) 재료는 설정의 제외 재료(`GetUserGenerationPreferencesUseCase`, 지금 값. 빠른 생성·커스텀·다시 받기 모두 항상)에 커스텀에서 고른 칩을 더한 것입니다. 요청과 도메인 타입은 `AllergenCode`(`user/domain`, ERD 부록 B)이고, 모르는 코드는 `400 INVALID_INPUT`입니다.
- 식단표: 칸마다 생성 때 레시피 전체를 만듭니다(칸 상세를 나중에 만들지 않음). 같은 재료 수량을 여러 끼니에 겹쳐 쓰지 않게 계산합니다(각 칸 레시피 재료 기준, 칸별 예정 재료 테이블 없음). 재료로 만들 수 있는 일수까지만 생성하고(BASIC 최대 5일, PREMIUM 7일), 그다음 부족한 재료를 장바구니에 담습니다.
- 성공한 생성만 횟수를 차감합니다. 한도는 [`spec/domain-rules.md`](../agent/spec/domain-rules.md)(영문)에 있습니다. 횟수 기능(`quota`)은 남은 횟수를 저장하지 않고 `usage_logs`에서 오늘(레시피)·이번 달 1일(식단표) 이후 행을 세어 계산합니다. 차감은 결과를 저장하는 트랜잭션 안에서 `ConsumeRecipeQuotaUseCase`(레시피)나 `ConsumeMealPlanQuotaUseCase`(식단표)로 하고, 회원 단위 advisory lock을 걸어 동시에 요청해도 한도를 넘지 않습니다. `remake.quota.enforced=false`면 한도 검사만 끕니다(기록은 남음). 이 값은 `application-local.yml`에만 있고(`QUOTA_ENFORCED`, 로컬 기본 `false`) 개발자가 자기 Gemini 키로 반복 테스트하기 위한 것입니다. 운영과 테스트는 기본값 `true`입니다. 개발자는 각자 자기 무료 키를 `backend/.env`에 넣습니다.
- LLM은 Google Gemini(무료 티어)입니다. `GenerateRecipeAiPort`(`recipe/application/port/out`)를 `GeminiRecipeAdapter`(`recipe/adapter/out/ai`)가 구현합니다. 식단표는 다른 기능의 `Port`를 쓸 수 없어서 자기 포트 `MealStepsAiPort`(`mealplan/application/port/out`, #707)를 둡니다. 칸마다 요리·재료·양은 서버가 고르고(`MealPlanDishSelector`), AI는 조리 단계·팁·기본 양념 양만 씁니다: 식단표 전체 칸은 `writePlan`, 칸 교체(42)의 칸 하나는 `writeSlot`입니다. 이 포트는 `GeminiMealPlanAdapter`(`mealplan/adapter/out/ai`)가 구현하고 자기 `RestClient`를 씁니다: `writePlan`은 한 번에 모든 칸을 받고 서버 작업으로 돌기 때문에 응답 대기 90초, `writeSlot`은 사용자가 기다리므로 연결 5초 + 읽기 20초입니다. 두 어댑터 모두 서버에 기록을 남기지 않는 `generateContent` API에 `responseMimeType: application/json`과 `responseSchema`를 지정해 부르고, 규칙은 시스템 지시에, 데이터는 사용자 메시지에 JSON으로 넣습니다(레시피: 옵션 코드와 냉장고 재료, 식단표: 고른 칸·`avoid`·`pantry`). 냉장고 재료 이름은 DB 값이지만 사용자가 입력한 글자라서, 지시가 아니라 데이터로 다루라고 시스템 지시에 적습니다.
- 설정: `remake.gemini.api-key`(`GEMINI_API_KEY`), `remake.gemini.model`(`GEMINI_MODEL`, 기본 `gemini-3.5-flash-lite`). 키는 로컬은 `backend/.env`, 운영은 서버 `.env`에 넣고 `compose.prod.yml`이 백엔드에 넘깁니다. 운영 키는 운영 전용 Google Cloud 프로젝트의 키라 로컬에서 쓰지 않습니다. 영수증 판독도 같은 키·모델·기본 주소를 사용하며 제한 시간은 30초입니다. 키가 비어 있으면 생성은 `AI_UPSTREAM_ERROR`, 영수증 판독은 `OCR_UPSTREAM_ERROR`가 납니다. 키를 요청 본문이나 로그에 넣지 않습니다.
- 어댑터 호출 한 번은 25초 제한이고 재시도하지 않습니다(레시피 생성: 연결 5초 + 읽기 20초, `GeminiClientConfig`. 두 번 부르고 쉬는 시간까지 가장 나쁜 경우 51.5초). 재시도는 Service가 1회 하므로(`AI_INVALID_RESPONSE` 뒤에도) 두 번 불러도 API 제한 60초 안에 끝납니다. 식단표: `writePlan` 호출 한 번은 90초 제한입니다(`GeminiMealPlanClientConfig.READ_TIMEOUT`, 실측 뒤 조정). 공급자 과부하·분당 한도 초과(Gemini 503·429, `MealPlanAiBusyException`, 코드는 그대로 `AI_UPSTREAM_ERROR`)는 3·5·7·9초, 그다음은 10초씩 쉬며 최대 9번 더 시도합니다(총 10번, 쉬는 시간 합 74초, `remake.meal-plan.ai-busy-retry-delays`). 서버 작업이라 사용자가 기다리지 않고, 11-24 실측에서 503이 잦았으며, 429는 1.5초 뒤 1번만 다시 부르면 OCR·레시피 생성과 같이 쓰는 무료 분당 한도의 같은 1분 안이라 또 거절되기 때문입니다. 칸 교체(42)는 사용자가 기다리므로 503·429에서 쉬지 않고 `AI_UPSTREAM_ERROR`로 실패합니다. 거절도 AI Studio 사용량에 요청으로 세어지므로, 레시피 생성과 같이 쓰는 무료 분당 한도를 아끼려고 몰아서 보내지 않고 간격을 둡니다. "1회 재시도" 정책과 달라 PO 확인이 필요한 제안입니다. 이 모든 재시도는 작업 제한 120초 안에서 돕니다. `MealPlanGenerationJobAdapter`가 `job.deadline()`에 도는 타이머를 걸어 아직 `GENERATING`인 식단표를 `AI_TIMEOUT`으로 실패 처리하고, 작업이 끝나면 타이머를 취소합니다. Service는 쉬고 나면 제한 시각에 닿는 재시도는 하지 않고, 제한 시각 뒤에 온 결과는 저장하지 않습니다. `writePlan` 응답에서 빠진 칸은 `remake.meal-plan.ai-retry-delay`(1.5초) 뒤 그 칸만 한 번 더 부르고, 그래도 빠진 칸이 있으면 `AI_INVALID_RESPONSE`로 실패하며 횟수는 쓰지 않습니다. `MealPlanComposer.usableSteps`는 단계가 빈 칸과, 양념 줄·단계·팁에 제외 재료에 걸리는 기본 양념을 쓴 칸도 빠진 칸으로 봅니다. 그 밖의 AI 오류(`AI_UPSTREAM_ERROR`·`AI_TIMEOUT`·`AI_INVALID_RESPONSE`)는 같은 시간 뒤 한 번 더 부릅니다(`MealPlanGenerationJobService.callWithRetry`, 지금 규칙). 에러 변환: 시간 초과 → `AI_TIMEOUT`, HTTP 오류(429·503 포함)·연결 실패·안전 필터 거절·키 없음 → `AI_UPSTREAM_ERROR`, JSON 아님·후보 없음·`MAX_TOKENS` → `AI_INVALID_RESPONSE`. 공급자 쪽은 상태 코드만 로그에 남기고 에러 문구는 남기지 않습니다.
- `GeneratedRecipeValidator`가 AI 응답을 `Recipe`로 바꿉니다: 인분은 요청 값을 쓰고, 14개 코드에 없는 단위의 재료는 그 줄만 빼고(남은 줄이 없으면 `AI_INVALID_RESPONSE`), 모르는 냉장고 ID는 "냉장고에 없는 재료"로 보고, `TO_TASTE`는 양을 비우고, 양은 소수 셋째 자리로 반올림합니다. 재료 보충이 OFF면 냉장고에 없는 재료는 모두 `AI_INVALID_RESPONSE`입니다. 기본 양념(소금, 식용유)과 `PINCH`·`TO_TASTE` 줄도 예외가 아닙니다. 양념도 다른 재료처럼 사용자가 등록해 관리하는 품목입니다(#158). 예외는 물 하나입니다(`GeneratedRecipeValidator.WATER`, 이름이 정확히 "물", 레시피 영역 담당 결정). 물은 냉장고에 등록하는 품목이 아니라서 냉장고에 없어도 쓰고, 부족한 재료로 세지 않습니다(이벤트 `shortage_count`, 장바구니). `PINCH`·`TO_TASTE`는 "요리 완료 때 차감하지 않는다"는 뜻일 뿐입니다.
- 무료 티어 한도는 Google Cloud 프로젝트 단위로 분당 15회, 하루 500회입니다(미국 태평양 시간 자정에 초기화). 레시피 한 건은 약 800토큰, 5~10초입니다. 식단표 생성은 칸마다 모델을 부르면 안 되고, 식단표 하나를 한 번(또는 몇 번)에 만들어야 분당 15회 안에 들어옵니다.
- 레시피를 보여 주는 목록 한 줄(저장 목록 33, 식단표 40·42, 공유 49·50, 내 공유 글 목록 `GET /user/shared-recipes/mine`)은 `IngredientSummary.of`(`recipe/domain`)로 `ingredientSummary`·`extraIngredientCount`를 만듭니다. 레시피 재료 순서대로 앞 3개 이름을 `" · "`로 잇고 나머지 개수를 줍니다(화면은 "+N", 0이면 생략). 물·`PINCH`·`TO_TASTE` 줄도 그대로 셉니다(레시피 영역 담당 결정, 피그마 p4.1·p4.1.4). 다른 기능은 레시피 한 줄을 `GetRecipeListItemsUseCase`(레시피 id 목록으로 제목·요약·즐겨찾기)로 읽습니다. 공유 영역은 남의 공개 레시피 요약을 `GetRecipeIngredientSummariesUseCase.getIngredientSummaries`(레시피 id 목록 → id별 `IngredientSummary`)로 한 번에 읽습니다. 볼 수 있는지 확인하지 않으므로 부르는 쪽이 숨기지 않은(VISIBLE) 공유 글의 원본 레시피 id만 넘깁니다. 내 공유 글 목록(#701)은 원본이 늘 토큰 주인의 레시피이므로 이 함수 대신 `getOwnIngredientSummaries(userId, ids)`로 읽습니다. 이 함수는 재료 조회 한 번으로 그 사용자의 레시피만 돌려줍니다. 숨김 정책이 제목을 가린 글은 요약 필드를 null로 줍니다.
- 저장 목록 `AVAILABLE`(바로 가능): 물을 뺀 모든 재료가 내 냉장고에 같은 이름으로, 소비기한 안에 있는 레시피입니다. 양은 단위 환산(#63) 전까지 비교하지 않습니다. 저장한 공유 레시피는 다른 사람 냉장고의 재료 id를 가리키므로 이름으로 비교합니다.
- 단위 환산은 `UnitConversion`(`recipe/domain`, #63) 한 곳에서만 합니다. 무게↔무게, 부피↔부피(큰술 15ml·작은술 5ml·컵 200ml), 개수 단위는 같은 단위끼리만, `PINCH`·`TO_TASTE`는 바꾸지 않고, 결과는 소수 셋째 자리에서 반올림합니다. 식단표 배정(`StockUnits`)과 장바구니 → 냉장고(`CartFridgeQuantity`)도 이 클래스를 씁니다. 환산 표를 따로 만들지 않습니다.
- 부피 ↔ 무게 환산 계약(#610, #588에서 결정): 부피(ML·L·TBSP·TSP·CUP)를 무게(G·KG)로, 또는 그 반대로 바꾸는 것은 `UnitConversion.convertWithGramsPerMl(amount, from, to, gramsPerMl)`만 합니다. `gramsPerMl`은 `GetIngredientVolumeWeightUseCase`(사전 이름 정확히 일치, `ingredient_volume_weights`, ERD 37번)로 받고, 재료별 값을 코드에 적지 않습니다. 예외는 `MealPlanSeasoningDensity`(`mealplan/domain`, #707) 하나입니다. `MealPlanStockReader.loadFridge`가 환산표 값이 없는 냉장고 `SEASONING` 줄에 기본 양념 6가지(소금·설탕·고추장·된장·후추·깨)의 근사값을 채우며, 식단표 배정 장부와, 식단표가 장바구니에 담을 부피 단위 양념 줄을 사전 단위(g)로 바꿀 때(`MealPlanComposer.toCartUnit`, 근사 표시 없이 담김)만 씁니다. 환산표 값이 먼저입니다. 장바구니 기능 자체(`CartAdditionService`)·요리 완료 차감·화면 표시는 이 값을 쓰지 않습니다.
  - 기존 `convert`는 바뀌지 않고 g/ml을 쓰지 않습니다.
  - 같은 종류끼리: `convert`와 같은 값, `approximate=false`.
  - 값이 있을 때 부피 ↔ 무게: `양 × factor(from) × gramsPerMl ÷ factor(to)`(무게 → 부피는 `gramsPerMl`로 나눔), `approximate=true`. 예: g/ml 0.5에서 2큰술 → 30ml → 15g.
  - 값이 없거나(null·0 이하), 개수 단위, `PINCH`·`TO_TASTE`, 양이 null이면 `convert`처럼 빈 값입니다. 호출하는 쪽은 종류가 다른 단위일 때의 지금 동작을 그대로 둡니다.
  - 반올림: 마지막에 한 번 나눌 때 소수 셋째 자리, `HALF_UP`(냉장고 양과 같은 자릿수). 중간에는 반올림하지 않습니다.
  - 반환 타입은 `ConvertedAmount(amount, approximate)`입니다. 근사 결과는 화면에서 근사값으로 보여 주고, 요리 차감에서는 사용자가 양을 확인합니다.
- 요리 미리보기(31)는 레시피 재료마다 같은 이름이고 소비기한이 지나지 않은 내 냉장고 재료와 짝짓습니다. 같은 이름의 행이 여러 개면 단위를 환산할 수 있는 행을 우선 고르고(여럿이면 소비기한이 가장 빠른 것), 환산 가능한 행이 없으면 소비기한이 가장 빠른 행을 고릅니다(#588). 물·`PINCH`·`TO_TASTE`·양 없는 줄은 뺍니다. 환산은 `GetIngredientVolumeWeightUseCase`와 `UnitConversion.convertWithGramsPerMl`(#610)로 냉장고 단위로 바꾸고 남은 양을 넘지 않게 하며, 같은 종류는 `approximate=false`, 환산표로 부피↔무게를 바꾼 경우는 `approximate=true`(차감 화면에서 수정 전까지 근사값으로 표시), 바꿀 수 없으면(1개 ↔ 300g, 영수증 `PACK` 재고 ↔ g, #145) `amount=null, approximate=false`로 두어 사용자가 정합니다. 요리 완료(32)는 `ConsumeIngredientUseCase`(via `COOK`, E25 발행)로 모두 함께 성공하거나 실패하게 빼고, 오늘 식단 칸은 `MarkMealSlotCookedUseCase`로 표시합니다. 칸이 지워졌거나 다른 레시피로 바뀌었으면(삭제·덮어쓰기·교체) 표시만 건너뛰고 요리 완료는 성공합니다(레시피 영역 담당 결정).
- `recipe_ingredients`의 줄마다 `category_code`(V28, #76)를 저장해 부족 재료를 장바구니에 담을 수 있게 합니다. `GeneratedRecipeValidator`가 정합니다: 사전 이름과 정확히 같으면 사전 카테고리, 아니면 그 줄의 냉장고 재료 카테고리, 아니면 AI가 고른 값(12개 코드 중 하나, 애매하면 `ETC`). AI 값이 코드에 없으면 비웁니다. 내 레시피 저장(34)은 재료 보충으로 들어간 줄 중 소비기한 안의 내 냉장고에 없는 것을 `AddCartItemsUseCase`로 넘기고, 카테고리도 없고 사전에도 없는 줄은 건너뛰며 저장은 계속합니다.
- 식단표 칸 레시피(#91, #707)는 서버가 칸을 만들 때 넣은 카테고리를 그대로 씁니다: 냉장고 줄은 그 냉장고 재료의 카테고리(비어 있으면 사전 카테고리), 살 재료 줄은 사전 카테고리(`MealPlanIngredientNames.categoryOf`), AI가 쓴 기본 양념(`MealPlanSeasonings`)은 `SEASONING`입니다. 줄은 `StockLedger`가 양을 그 냉장고 행의 단위로 바꿀 수 있고 남은 양이 넉넉할 때만 냉장고 재료에 연결됩니다(기한이 빠른 행부터). 아니면 필수 재료는 그 요리를 후보에서 빼고, 곁재료와 양념은 살 재료 줄이 됩니다. 살 재료 줄은 사전 단위를 씁니다(`MealPlanPurchaseUnitsResolver` → `ResolveIngredientUnitUseCase.resolveUnits`). `MealPlanCartItems`가 칸의 부족 재료(`SlotIngredient.isShortage`)를 원본 `recipeId`와 칸 id를 넣은 `CartAdditionCommand`로 바꾸고, 같은 이름의 냉장고 재료가 있어도 담습니다. 카테고리가 없는 줄과 이름이 50자를 넘는 줄은 건너뜁니다. 생성은 `MealPlanResultWriter`에서 담습니다. 칸을 지우거나(41, 38 덮어쓰기) 칸 레시피를 바꾸기(42) 전에 칸 id → 빠지는 레시피 id로 `CleanUpMealPlanSlotCartItemsUseCase`를 부릅니다. 손대지 않은 행은 지우고, 고친 행과 저장한 레시피의 행은 연결만 비웁니다. 교체는 그다음 새 레시피의 행을 담으며, 모두 한 트랜잭션입니다.
- 식단표 재료 사전(#288, #707): `LoadMealPlanCombinationRulesPort`(`MealPlanCombinationRulesJsonAdapter`, `resources/mfds/combination-check.json`)로 `MealPlanCombinationRules`(`mealplan/domain`)를 읽습니다. 식단표는 그중 사전 부분만 씁니다: `MealPlanIngredientNames`와 요리 목록 확인은 `catalog`·`synonyms`를 쓰고, `keyOf`·`isDictionaryName`은 공유 레시피 연결(후속 #733)을 위해 남겨 둡니다. 재료는 서버가 고르므로 AI 응답에는 조합 검사를 하지 않습니다. `keyOf`는 재료 이름을 스크립트(`Rules.key`)와 같은 순서로 맞춥니다: 짧은 "○○밥" → 쌀, `aliases`, 사전 이름과 같음, 들어 있는 사전 이름 중 가장 긴 것(두 글자 이상, 같은 길이면 이름에서 더 뒤에 있는 것. 한국어 합성어는 뒤가 중심이라서: 당근주스 → 주스), `synonyms`, `groups`. `MealPlanCombinationRulesJsonAdapterTest`는 스크립트가 쓴 `backend/src/test/resources/mfds/combination-check-expected.json`과 키를 모두 비교하고, `MealPlanCombinationCatalogSyncTest`는 JSON의 사전 사본이 마이그레이션된 `ingredient_catalog`와 다르면 실패합니다. 로그에는 개수만 남기고 재료 이름은 남기지 않습니다. 목록을 바꾸려면 `scripts/mfds`를 고치고 스크립트를 다시 돌리며, Java의 이름 맞추기는 스크립트와 똑같이 둡니다.
- 식단표 공유 레시피 후보: 아직 연결하지 않았습니다(후속 #733). PR #711에서 변환기와 후보 불러오기를 만들었지만, 공유 레시피가 알레르기 거르기를 빠져나갈 수 있어 머지 전에 뺐고 #733에서 다시 넣습니다. 구조1이 쓰던 공유 참고 레시피 조회(`GetReferenceSharedRecipesUseCase`, `share/application/port/in`)는 그때까지 부르는 곳이 없습니다.

## 예약 작업 (한국 시간)

| 작업 | 시각 | 하는 일 |
| --- | --- | --- |
| 소비기한 알림 | 매일 09:00 | `EXPIRY_SOON`(3일 이하, 재료마다), `EXPIRED`(하루 한 건) 생성(앱 안 알림만, 기기 푸시 없음). 탈퇴한 사용자는 제외(알림 받기 설정은 없음, PR #702 리뷰). `ingredient_expired`, `notification_sent` 발행. `EXPIRY_SOON`은 재료 저장 직후에도 만든다(#621): 재료 서비스가 `CreateExpirySoonNotificationUseCase`를 부르면, 부른 쪽 트랜잭션이 커밋된 뒤 알림마다 따로 `REQUIRES_NEW` 트랜잭션(`ExpirySoonNotificationWriter`)으로 저장하고, 고유 인덱스 충돌은 건너뛰고 다른 실패는 로그만 남긴다 |
| 주간 랭킹·보상 | 월요일 0시 | 지난주 TOP 100을 `shared_recipe_weekly_ranks`에 확정하고, 상위 레시피 3개의 작성자에게 레시피 생성 +10/+6/+3회(한 달 유효)를 한 트랜잭션에서 지급. 규칙은 [ERD](erd.md) 22번 테이블. `weekly_reward_granted` 발행 |
| 랭킹 스냅샷 정리 | 매시 15분, KST | 생성 후 24시간 이상 지난 인기순 조회 세션과 연결 항목을 함께 삭제(#398). 이벤트 없음 |
| 영수증 정리 | 매일 새벽 | 구매일 기준 6개월 지난 영수증을 이미지·품목과 함께 삭제 |
| 구독 자동 결제 | 매일 새벽 | `next_billing_date`가 오늘 이하(`<= 오늘`, 놓친 실행 포함)인 ACTIVE 구독을 billingKey로 결제하고 한 달 연장. CANCELED는 결제 없이 종료. 한 실행에서는 구독당 한 주기만 청구하고 남은 도래분은 다음 배치에서 처리. 결제는 DB 트랜잭션 밖(첫 결제와 동일). 실패 확정은 토스 4xx(`PAYMENT_FAILED`) 또는 주문 조회 404만; 조회·복호화·네트워크 업스트림 오류는 구독을 ACTIVE로 두고 재시도. 승인 직후 저장 TX에서 CANCELED/ENDED·청구일 불일치면 토스 결제를 취소하고 연장하지 않음. 구독마다 예외를 격리해 한 건 실패가 나머지를 막지 않음. 확정된 자동 결제 실패 시 즉시 종료. 두 종료 모두 ENDED·`billing_key` 비움·`users.plan` BASIC(11/24 결제 약관). E88 `end_reason`은 해지 만료·자동 결제 실패 모두 `canceled`. 연장은 가입일의 일을 청구 앵커로 유지(1/31 → 2/28 → 3/31) |
| 이벤트 보관 | 매일 3시 30분 | 서버가 받은 시각 `created_at`(화면이 보낸 `occurred_at` 아님)이 오늘 0시 기준 180일 전보다 이른 원본 이벤트를 한 번에 10,000행씩, 묶음마다 따로 커밋하며 지움(`EventRetentionService`). 지울 행은 `idx_events_created_at`(V54)로 찾음. 이벤트 없음. 일별 집계 테이블 없음 |

- 하루·한 달 횟수 초기화 작업은 없습니다. 남은 횟수는 `usage_logs`로 계산합니다. 그 밖의 정리 작업은 ERD의 구현 규칙에 있습니다.

## 이벤트 발행 (`EventTracker`)

이벤트 계약은 [`spec/events.md`](../agent/spec/events.md)(영문)에 있습니다. API별 발행 이벤트는 [`spec/api-summary.md`](../agent/spec/api-summary.md)(영문)의 "Events" 열에 있습니다.

- 트래커는 `event` 기능이 하나만 가집니다. 다른 기능은 `event` 기능의 UseCase로만 부릅니다(제안: `eventTracker.track(EventName.RECEIPT_SAVED, Screen.RECEIPT_RESULT, props)`, 최종 시그니처는 이벤트 담당자가 정함).
- API가 끝나는 지점에서 성공·실패·거절 모두 정의서대로 발행합니다. 사용자 행동 하나는 CLIENT나 SERVER 중 한쪽에서 한 번만 기록합니다.
- 트랜잭션 커밋 뒤에 비동기로 저장합니다. 트래킹은 요청을 막거나 실패시키지 않습니다. 오류는 삼키고 로그만 남깁니다.
- 이벤트 이름과 속성은 이벤트 정의서와 같은 enum이나 상수 클래스로 관리합니다. 이벤트 이름을 문자열로 직접 쓰지 않습니다.
- 트래커가 개인정보를 거릅니다: 그 이벤트의 허용 속성 목록에 없는 키는 버리고, 25개를 넘거나 중첩된 객체는 거부합니다. 속성은 문자·숫자·참거짓만 평평하게 둡니다.
- 공통 값을 채웁니다: `user_id`(내부 ID), `session_id`, `source`(CLIENT/SERVER), `screen`, `platform`, `app_version`, `is_seed`, `occurred_at`.
- `POST /api/v1/user/events`는 클라이언트 이벤트를 최대 50개 받고, 모르는 이름은 버리고, 202 `{ accepted, rejected }`로 응답합니다. 50개를 넘으면 `EVENT_BATCH_TOO_LARGE`. 같은 회원의 같은 `clientEventId`는 한 번만 저장합니다(`ON CONFLICT DO NOTHING`, V55). 다시 보낸 이벤트도 `accepted`로 세므로 프론트는 큐에서 뺄 수 있습니다.

## 꼭 써야 하는 테스트

테스트 작성 방법: [백엔드 테스트](backend-testing.md).

- 비즈니스 규칙 단위 테스트: 횟수 계산(성공만 차감, 같은 회원 동시 요청), 단위 환산(같은 종류끼리만; 큰술 15ml, 작은술 5ml, 컵 200ml; 꼬집·약간은 차감 안 함), 소비기한 상태, 식단표 재료 배정과 부족 계산, 랭킹과 `rankChange`, 중복 영수증, 영수증 보관.
- OCR·LLM 어댑터는 가짜로 바꾸고 시간 초과·잘못된 응답 경우를 테스트합니다.
- 어드민 API(61~71): 어드민이 아니면 403 `FORBIDDEN`인지 테스트합니다.

## 시간별 레시피 순위 기준 (#729)

KST 매시간 정각에 전체 자격 대상 TOP 100을 주간 보상 기록·사용자별 페이징 세션과 별도로 기록해요. 시간별 완료 선점과 순위 저장을 원자적으로 처리하고, 중복·동시 실행은 확정된 기준을 덮어쓰지 않아요. 기준 없음·동일 순위의 변동은 null이에요. 현재 순위는 새 첫 조회에서 계산하고 cursor 더 보기 동안 순위·변동을 고정해요. 이전 주·구 비교 방식의 인기순 커서는 거부해요. 누락 시간은 소급 집계하지 않으며 지연 실행 시 삭제된 저장·과거 공개 상태를 복원할 수 없어요. 집계 때 24시간보다 오래된 기록을 정리해요. 새 이벤트나 환경 설정은 필요하지 않아요.
