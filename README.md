<div align="center">

# REMAKE

### 냉장고 속 재료부터 오늘의 식탁까지, REMAKE

<img src="docs/assets/readme/banner.png" alt="REMAKE 서비스 소개" width="900" /> 

**있는 재료로 더 맛있게, 남김없이 더 알뜰하게.**

[서비스 바로가기](https://remake.newlecture.com/) · [Figma](https://www.figma.com/design/SUygagihEjSRShC0qLGx3U/REMAKE) · [개발 문서](docs/README.md)

</div>

## 목차

- [프로젝트 소개](#1-프로젝트-소개)
- [팀원 구성 및 개발 기간](#2-팀원-구성-및-개발-기간)
- [서비스 이용 흐름](#3-서비스-이용-흐름)
- [핵심 기능](#4-핵심-기능)
- [부가 기능](#5-부가-기능)
- [개발 환경 및 기술 스택](#6-개발-환경-및-기술-스택)
- [시스템 설계](#7-시스템-설계)
- [기술적 도전 및 트러블슈팅](#8-기술적-도전-및-트러블슈팅)
- [데이터 분석 및 사용성 테스트](#9-데이터-분석-및-사용성-테스트)
- [협업 방식 및 역할 분담](#10-협업-방식-및-역할-분담)
- [실행 방법 및 관련 문서](#11-실행-방법-및-관련-문서)
- [프로젝트 회고](#12-프로젝트-회고)

## 1. 프로젝트 소개

### 냉장고에 뭐가 있었더라?

장을 보고 돌아온 뒤 어떤 재료가 남았는지 잊어버리거나, 소비기한이 지나 식재료를 버린 경험이 있나요? 매일 반복되는 메뉴 고민과 번거로운 식재료 입력은 꾸준한 냉장고 관리를 어렵게 합니다.

REMAKE는 영수증 인식과 AI를 활용해 식재료의 구매부터 보관, 요리, 소비까지 연결하는 모바일 중심 식생활 관리 서비스입니다. 특히 1~2인 가구가 보유한 재료를 효율적으로 활용하도록 돕는 것을 목표로 합니다.

| 번거로운 재료 등록 | 반복되는 메뉴 고민 | 식재료 낭비 |
| :---: | :---: | :---: |
| 영수증 OCR로 등록 | 냉장고 기반 AI 레시피·식단 | 소비기한 관리와 사용·폐기 기록 |

단순한 레시피 추천을 넘어, 재료 관리와 식단 계획을 연결하고 사용자 행동 데이터를 통해 서비스 개선 방향을 찾고자 합니다.

## 2. 팀원 구성 및 개발 기간

| 이준호 | 한윤수 | 김재연 | 최유리 |
| :---: | :---: | :---: | :---: |
| [<img src="https://github.com/JUNHORANG.png?size=120" width="100" alt="이준호 GitHub 프로필" />](https://github.com/JUNHORANG) | [<img src="https://github.com/Yunsu0407.png?size=120" width="100" alt="한윤수 GitHub 프로필" />](https://github.com/Yunsu0407) | [<img src="https://github.com/jykim78982.png?size=120" width="100" alt="김재연 GitHub 프로필" />](https://github.com/jykim78982) | [<img src="https://github.com/ureeStar.png?size=120" width="100" alt="최유리 GitHub 프로필" />](https://github.com/ureeStar) |
| [@JUNHORANG](https://github.com/JUNHORANG) | [@Yunsu0407](https://github.com/Yunsu0407) | [@jykim78982](https://github.com/jykim78982) | [@ureeStar](https://github.com/ureeStar) |
| PO · FE 리드 · 인증/구독 · 이벤트 | 식단표 · 배포 · CI/CD | 냉장고 · QA · 사용성 테스트 | 공유 · 장바구니 · PM 문서 |

| 이상호 | 김종수 | 이동준 |
| :---: | :---: | :---: |
| [<img src="https://github.com/DavidLee534.png?size=120" width="100" alt="이상호 GitHub 프로필" />](https://github.com/DavidLee534) | [<img src="https://github.com/ggwg1121.png?size=120" width="100" alt="김종수 GitHub 프로필" />](https://github.com/ggwg1121) | [<img src="https://github.com/dongjun1580.png?size=120" width="100" alt="이동준 GitHub 프로필" />](https://github.com/dongjun1580) |
| [@DavidLee534](https://github.com/DavidLee534) | [@ggwg1121](https://github.com/ggwg1121) | [@dongjun1580](https://github.com/dongjun1580) |
| 알림 · 관리자 · 신고/제재 | BE 리드 · AI 레시피 · ERD | 영수증 · OCR · 식비 |

**프로젝트 기간:** 2026.11.11(수) ~ 2026.12.10(목) (30일, 7명)

- 1차 사용성 테스트: 12월 2일
- 2차 사용성 테스트: 12월 7일
- 최종 발표: 12월 10일

## 3. 서비스 이용 흐름

![구매부터 소비까지의 서비스 흐름](docs/assets/readme/user-flow.png)

영수증 또는 직접 입력으로 재료를 등록하고, 보유 재료를 기반으로 레시피와 식단을 계획합니다. 부족한 재료는 장바구니로 연결하고, 요리 후 사용량을 냉장고에 반영합니다.

## 4. 핵심 기능

### 4-1. 영수증 OCR 기반 식재료 등록

**영수증 사진 한 장으로 번거로운 식재료 입력을 줄입니다.**

- 구매 품목과 금액을 인식하고 비식품은 제외합니다.
- 인식된 식재료의 이름·수량 등을 확인하고 필요한 경우 수정한 뒤 등록합니다.
- 영수증과 품목, 냉장고 재료를 함께 저장하며 중복 등록을 방지합니다.

| 영수증 업로드 → 인식 결과 확인 → 등록 완료 |
| :---: |
| <img src="docs/assets/readme/receipt-ocr.gif" alt="영수증 업로드 → 인식 결과 확인 → 등록 완료" width="300" /> |

> 테스트 영수증 시연이며 OCR 대기 및 품목 보정 과정 일부를 편집했습니다.

### 4-2. 냉장고 식재료 관리

**무엇이 남았고, 무엇을 먼저 소비해야 하는지 한눈에 확인합니다.**

- 식재료별 수량·보관 위치·소비기한을 관리합니다.
- 재료 직접 등록·수정과 사용·폐기 기록을 지원합니다.
- 사용 또는 폐기한 수량을 남은 재고에 반영합니다.

| 냉장고 목록 | 재료 등록 | 사용·폐기 |
| :---: | :---: | :---: |
| <img src="docs/assets/readme/fridge.png" alt="냉장고 목록" width="250" /> | <img src="docs/assets/readme/fridge-manage.gif" alt="재료 등록" width="250" /> | <img src="docs/assets/readme/fridge-consume.gif" alt="사용·폐기" width="250" /> |

### 4-3. 맞춤형 AI 레시피

**오늘의 메뉴를 보유한 식재료에서 찾습니다.**

- 빠른 레시피와 조리 조건을 선택하는 커스텀 레시피를 제공합니다.
- 제외 재료 및 재료 보충 설정을 반영하고 생성 결과를 서버에서 검증합니다.
- 레시피 저장, 조리 단계 음성 안내, 요리 완료 후 재고 차감을 지원합니다.

| 빠른 레시피 | 커스텀 레시피 | 요리 완료 및 차감 |
| :---: | :---: | :---: |
| <img src="docs/assets/readme/recipe-quick.gif" alt="빠른 레시피" width="250" /> | <img src="docs/assets/readme/recipe-custom.gif" alt="커스텀 레시피" width="250" /> | <img src="docs/assets/readme/recipe-cook.gif" alt="요리 완료 및 차감" width="250" /> |

<details>
<summary>레시피 상세 화면</summary>

<img src="docs/assets/readme/recipe-detail.png" alt="레시피 상세" width="300" />

</details>

### 4-4. AI 식단표

**매일 반복되는 메뉴 고민을 식단 계획으로 줄입니다.**

- 식단 목적과 끼니 등 조건을 선택하면 비동기 생성 작업을 요청합니다.
- 재고를 고려해 요리와 수량을 배정하고 AI가 조리법을 작성합니다.
- 달력에서 날짜별 식단과 상세 레시피를 확인하며 부족 재료는 장바구니로 연결합니다.

| 식단표 생성 | 달력 및 결과 | 끼니별 레시피 상세 |
| :---: | :---: | :---: |
| <img src="docs/assets/readme/meal-plan.gif" alt="식단표 생성" width="250" /> | <img src="docs/assets/readme/meal-calendar.png" alt="달력 및 결과" width="250" /> | <img src="docs/assets/readme/meal-detail.gif" alt="끼니별 레시피 상세" width="250" /> |

> 식단표 화면은 12월 9일 로컬 개발 환경에서 촬영했습니다(PR #748·#750 반영, 제출 기록 기준). 생성 대기 구간을 편집했습니다.

### 4-5. 식비 및 소비 패턴 분석

**얼마나 구매하고 얼마나 버렸는지 확인합니다.**

- 월별 식재료 구매 금액과 폐기 금액을 확인합니다.
- 카테고리별 지출 비중과 날짜별 구매 내역을 조회합니다.

| 월별 식비 | 소비 패턴 |
| :---: | :---: |
| <img src="docs/assets/readme/spending.png" alt="월별 식비" width="280" /> | <img src="docs/assets/readme/spending-patterns.png" alt="소비 패턴" width="280" /> |

> 화면의 금액은 촬영용 테스트 계정의 집계이며 실제 사용자 성과 지표가 아닙니다. GIF는 기능 소개용으로 실제 응답 시간을 나타내지 않습니다.

## 5. 부가 기능

| 기능 | 설명 |
| --- | --- |
| 소셜 로그인·온보딩 | 카카오·네이버·구글 인증, 가구원 수와 제외 재료 설정 |
| 영수증 보관함 | 등록한 영수증과 구매 내역 확인 |
| 장바구니 | 부족 재료 관리, 구매량 자동 차감, 냉장고 이동 |
| 레시피 공유·랭킹 | 레시피 공유, 탐색, 저장 및 주간 랭킹 |
| 알림 | 소비기한 및 생성 결과 등 주요 알림 확인 |
| 구독·설정 | 프리미엄 구독 및 개인 설정 관리 (결제는 테스트 모드) |

<details>
<summary>부가 기능 시연 및 화면 모아보기</summary>

| 소셜 로그인 | 온보딩 | 사용자 설정 |
| :---: | :---: | :---: |
| <img src="docs/assets/readme/login.png" alt="소셜 로그인" width="250" /> | <img src="docs/assets/readme/onboarding.gif" alt="온보딩" width="250" /> | <img src="docs/assets/readme/settings.png" alt="사용자 설정" width="250" /> |

| 영수증 보관함 | 장바구니 | 냉장고 이동 |
| :---: | :---: | :---: |
| <img src="docs/assets/readme/receipt-history.png" alt="영수증 보관함" width="250" /> | <img src="docs/assets/readme/cart.png" alt="장바구니" width="250" /> | <img src="docs/assets/readme/cart-to-fridge.gif" alt="냉장고 이동" width="250" /> |

| 주간 랭킹 | 공유 레시피 저장 | 구독 테스트 결제 |
| :---: | :---: | :---: |
| <img src="docs/assets/readme/recipe-ranking.png" alt="주간 랭킹" width="250" /> | <img src="docs/assets/readme/recipe-share.gif" alt="공유 레시피 저장" width="250" /> | <img src="docs/assets/readme/subscription.gif" alt="구독 테스트 결제" width="250" /> |

| 알림 목록 | 알림 확인 및 이동 |
| :---: | :---: |
| <img src="docs/assets/readme/notification.png" alt="알림 목록" width="250" /> | <img src="docs/assets/readme/notification-flow.gif" alt="알림 확인 및 이동" width="250" /> |

> 온보딩·장바구니 이동·구독 시연은 대기 또는 중간 구간을 편집했습니다. 구독은 실제 과금이 아닌 Toss Payments 테스트 모드이며 인증·결제 정보 입력 구간은 생략했습니다.

</details>

## 6. 개발 환경 및 기술 스택

| 구분 | 기술 |
| --- | --- |
| Frontend | Next.js 16.4.6, React 19.3.0, TypeScript, TanStack Query, Zustand, React Hook Form, Zod, Serwist |
| Backend | Java 21, Spring Boot 4.1.2, Spring Data JPA, Spring Security, Gradle |
| Database | PostgreSQL 17, Flyway |
| API | REST, Springdoc OpenAPI, openapi-typescript, openapi-fetch |
| AI / 외부 연동 | Gemini, Typecast TTS, OAuth(카카오·네이버·구글), Toss Payments(테스트 결제), SMTP |
| Infrastructure | Docker, Docker Compose, Nginx, GitHub Actions, Blue/Green 배포 구성 |
| Test / Quality | JUnit Platform, Testcontainers, ArchUnit, Awaitility, ESLint, Prettier, MSW |
| Collaboration | GitHub, Notion, Figma |

<details>
<summary>프로젝트 폴더 구조</summary>

```text
REMAKE/
├── frontend/        # Next.js 애플리케이션
├── backend/         # Spring Boot 애플리케이션
├── docs/            # 개발·설계·QA 문서 및 자료
├── design/          # 디자인 자료
├── deploy/          # 배포 스크립트 및 Nginx 설정
├── scripts/         # 프로젝트 보조 스크립트
├── .github/workflows/ # CI/CD 및 협업 자동화
└── compose.prod.yml  # 운영 컨테이너 구성
```

</details>

## 7. 시스템 설계

### 시스템 아키텍처

![시스템 아키텍처](docs/assets/readme/architecture.png)

호스트 Nginx에서 HTTPS 요청을 받아 내부 프록시로 전달하고, `/api/`는 Spring Boot, 나머지는 Next.js로 라우팅합니다. 프론트와 백엔드는 각각 독립적인 Blue/Green 슬롯으로 전환하며 PostgreSQL과 업로드 볼륨을 유지합니다.

<details>
<summary>백엔드 및 외부 연동 중심 구성도</summary>

![백엔드 및 외부 연동 구성도](docs/assets/readme/system-architecture.png)

</details>

### ERD

![전체 ERD](docs/assets/readme/erd-overview.png)

<details>
<summary>도메인별 상세 ERD</summary>

![회원·결제](docs/assets/readme/erd-01-user-billing.png)

![냉장고·영수증](docs/assets/readme/erd-02-fridge-receipt.png)

![레시피·식단표](docs/assets/readme/erd-03-recipe-meal.png)

![공유·운영](docs/assets/readme/erd-04-share-ops.png)

</details>

[ERD 및 테이블 정의서](docs/developer/erd.md)

### CI/CD

![CI/CD 및 Blue/Green 배포 흐름](docs/assets/readme/cicd.png)

- PR에서 프론트·백엔드·배포 설정 변경에 해당하는 검사를 실행합니다.
- `dev` 머지 후 변경된 앱을 빌드하고 비활성 슬롯에 배포합니다.
- 헬스 체크 및 프록시 전환을 확인한 뒤 이전 슬롯을 종료하며 실패 시 이전 상태로 복구합니다.
- Flyway 마이그레이션 충돌, 필수 환경변수 누락 등은 CI에서 검출합니다.

### API 및 코드 구조

백엔드는 헥사고날 구조를 기반으로 도메인·유스케이스와 외부 어댑터를 분리합니다. API는 `/api/v1/{public|user|admin}`으로 구분하고, OpenAPI 스키마로 프론트 TypeScript 타입을 생성합니다. 공통 오류 응답 및 서버 인증 정책을 적용합니다.

[백엔드 규칙](docs/developer/backend-convention.md) · [CI](docs/developer/ci.md) · [배포](docs/developer/deployment.md) · [프론트 설계](docs/developer/frontend-blueprint.md)

## 8. 기술적 도전 및 트러블슈팅

### 8-1. AI 레시피 품질 검증 — 김종수

- **문제:** 비조리 재료 혼입과 제목·재료 불일치, 재료 사전과의 단위 불일치가 후속 재고 차감에 영향을 줬습니다.
- **해결:** 16종 시나리오와 7종 자동 점검을 구축하고 사전 재료 필터 → 프롬프트·퓨샷 계약 → 서버 사후 검증 및 1회 재시도로 분리했습니다.
- **검증 및 결과:** 7종 전체 통과율 0/16 → 58/60(96.7%). 표본 수가 다른 내부 평가이며 모든 레시피의 정확도를 뜻하지 않습니다. 실패 시 생성 횟수를 차감하지 않도록 설계했습니다.

### 8-2. AI 식단표 생성 안정화 — 한윤수

- **문제:** AI가 모든 끼니의 요리·재료·양을 결정하면 한 칸의 오류가 이후 식단까지 잘라내는 문제가 있었습니다.
- **해결:** AI 응답 65개를 분석한 뒤 서버가 재고 내 요리와 양을 배정하고 AI에는 조리법 작성만 맡겼습니다.
- **검증 및 결과:** 7일 완성 0/19 → 8/9, 평균 3.1일 → 6.8일, 평균 생성 시간 29.3초 → 16.0초(내부 비교). 요리 선택 범위는 264개로 제한됩니다. [#711](https://github.com/likelion-backendschool-9th/REMAKE/pull/711)

### 8-3. 식재료 동시 사용·폐기 — 김재연

- **문제:** 동시에 같은 재료를 읽고 차감하면 늦은 저장이 이전 결과를 덮어써 재고와 기록이 불일치했습니다.
- **해결:** 변경 작업에 SELECT FOR UPDATE 행 잠금을 적용하고 수정·삭제도 동일 경로를 사용했습니다.
- **검증 및 결과:** 재고 2에서 1씩 두 번 차감하면 재고 0, 기록 2건이 남도록 처리했습니다. 마지막 재고 동시 요청에서 늦은 요청은 기존 404로 처리합니다.

### 8-4. 장바구니 자동 차감과 단위 불일치 — 최유리

- **문제:** 참기름 1큰술과 영수증 320ml가 같은 재료임에도 단위가 달라 매칭되지 않았습니다.
- **해결:** 큰술·작은술·컵 환산을 적용한 뒤 재료별 계량 환산표로 보완했습니다. 기존 잔량 보존, 근사값 표시, 환산 불가 안내를 적용하고 장바구니 필요량만 차감하며 냉장고에는 실제 구매량을 등록하도록 연동했습니다.
- **검증 및 결과:** 1큰술=15ml, 5ml 구매 후 10ml 잔량 등 부분·전량 차감, 혼합 단위, 여러 행 및 롤백 검증. BE/FE 검사 통과, 배포 후 실물 영수증 전체 흐름 검증은 PR상 별도 확인 항목입니다. [#563](https://github.com/likelion-backendschool-9th/REMAKE/pull/563) · [#657](https://github.com/likelion-backendschool-9th/REMAKE/pull/657)

### 8-5. 공유 레시피 순위 변동과 페이지네이션 — 최유리

- **문제:** offset 방식이나 변동 가능한 저장 수 기반 커서는 순위 변경 시 중복·누락을 일으킬 수 있습니다.
- **해결:** 인기순 최초 TOP 100의 대상·순위를 DB 스냅샷으로 고정하고 24시간 만료를 적용했습니다. 최신순은 공유 시각·ID 커서로 처리하며 숨김·삭제는 매 페이지 확인하고 만료 시 처음부터 재조회합니다.
- **검증 및 결과:** 101위가 1위로 올라와도 최초 100개가 정확히 한 번씩 반환되는 HTTP 검증 및 만료·재시도·접근 범위 검증을 수행했습니다. [#523](https://github.com/likelion-backendschool-9th/REMAKE/pull/523)

### 8-6. 이벤트 중복 저장 및 유실 — 이준호

- **문제:** 페이지 이탈 시 keepalive 요청의 응답 전에 큐가 남아 중복 전송되고, 선삭제 방식은 로그인 전후 401에서 유실을 만들었습니다.
- **해결:** 인증 확인 상태에 따라 큐 제거 시점을 분리하고 pagehide/AbortError 및 bfcache 복귀를 처리했습니다. 긴 헤더는 전체 묶음을 실패시키지 않도록 해당 값만 비웁니다.
- **검증 및 결과:** 서버 긴 헤더 테스트에서 202 및 잘못된 값만 제거되는 동작을 확인했습니다. 수집 자료는 사용성 분석에 활용했습니다. 네트워크 전반의 exactly-once 보장을 주장하지 않습니다.

### 8-7. Blue/Green 배포 중 알림 배치 충돌 — 이상호

- **문제:** 두 슬롯의 스케줄러가 겹치면 회원별 일일 유니크 충돌로 배치 전체가 롤백될 수 있었습니다.
- **해결:** EXPIRED 저장에 ON CONFLICT DO NOTHING을 적용하고 충돌 회원은 성공 집합과 이벤트 발행 대상에서 제외했습니다.
- **검증 및 결과:** 선행 인스턴스가 이미 저장한 상황을 통합 테스트로 검증하고 병합했습니다. [#697](https://github.com/likelion-backendschool-9th/REMAKE/pull/697)

<details>
<summary>추가 트러블슈팅 8개 사례</summary>

#### 김재연 — 재료 이름 수정 시 단위 보존

기존 단위가 수정 전 사전 단위와 같을 때만 새 단위를 적용하고, 그렇지 않으면 수량과 단위를 유지합니다. 상세·수정 응답의 unitFollowsName으로 화면과 계약을 맞췄습니다.

#### 김재연 — Next.js 캐시 화면 입력 초기화

저장 성공 후 화면 숨김 시 폼을 초기화하고, 폼 번호로 늦은 단위 조회 응답을 무시했습니다. Playwright로 잔존 입력을 확인했습니다.

#### 김재연 — 이벤트 계약 불일치

정의서와 코드의 이름·속성 불일치를 발견해 계약 테스트를 추가하고 정의서만 변경해도 CI가 실행되도록 변경했습니다. 허용 값 대소문자는 후속 담당 작업으로 남겼습니다.

#### 김재연 — 폐기 기록 2,500건 렌더링

DOM 약 22,600개가 생성되는 병목을 재현하고 이슈로 해결 방향을 제시했습니다. 담당자가 API 변경 없이 50줄씩 렌더링하도록 개선했습니다.

#### 김재연 — 테스트 계정 상태 누출

일반 로그인 성공 및 기존 브라우저 상태 복구 시 테스트 표시를 정리하고 현재 계정 종류로 로그아웃 경로를 결정했습니다.

#### 한윤수 — Spring 테스트 컨텍스트 재사용

개별 테스트 설정을 IntegrationTestSupport로 통합하고 상태를 초기화해 앱 기동 3회→1회, 테스트 1,125개 통과를 확인했습니다. [#485](https://github.com/likelion-backendschool-9th/REMAKE/pull/485)

#### 이상호 — 알림 읽음 상태와 페이지네이션

openedAt 경계를 고정해 후속 페이지 읽음 오염을 막은 뒤 정책 변경에 맞춰 조회와 개별 읽음 API를 분리했습니다. 알림 회귀 테스트 43건 포함 통과. [#639](https://github.com/likelion-backendschool-9th/REMAKE/pull/639) · [#652](https://github.com/likelion-backendschool-9th/REMAKE/pull/652)

#### 이상호 — 미저장 레시피 만료 알림

날짜+3일과 72시간 기준 차이를 발견하고 선행 정책·마이그레이션 의존 관계를 맞춘 뒤 병합했습니다. 로컬에서 수행하지 못한 배치 통합 테스트는 CI 확인 대상으로 기록했습니다. [#686](https://github.com/likelion-backendschool-9th/REMAKE/pull/686)

</details>

## 9. 데이터 분석 및 사용성 테스트

### 이벤트 수집 및 운영 모니터링

![이벤트 수집과 관리자 집계 흐름](docs/assets/readme/event-flow.png)

클라이언트 행동 이벤트와 서버 처리 결과를 수집해 DB에 적재하고, 관리자 화면에서 기능별 지표와 퍼널을 확인합니다. 신고·사용자 제재 등 운영 기능도 제공합니다.

| 관리자 대시보드 | 퍼널 분석 |
| :---: | :---: |
| <img src="docs/assets/readme/admin-dashboard.png" alt="관리자 대시보드" width="450" /> | <img src="docs/assets/readme/admin-funnel.png" alt="퍼널 분석" width="450" /> |

<details>
<summary>신고·제재 관리 화면</summary>

<img src="docs/assets/readme/admin-moderation.png" alt="신고 및 제재 관리" width="850" />

</details>

> 관리자 화면은 기능 시연 자료로, 아래의 사용성 테스트 집계와 별개입니다.

### 1·2차 사용성 테스트

1차(12/2) 19명(개발자 10·일반인 9, 별점 응답 16명), 2차(12/7) 16명(개발자 10·일반인 6, 별점 응답 13명)이 AI 레시피 → 영수증 등록 → AI 식단표 순으로 과제를 수행했습니다.

![사용성 테스트 1차 및 2차 비교](docs/assets/readme/usability-results.png)

| 지표 | 1차 | 2차 |
| --- | ---: | ---: |
| 별점 12문항 평균(5점 만점) | 3.80 | 4.54 |
| AI 레시피 만족도 | 3.98 | 4.67 |
| 영수증 등록 만족도 | 3.56 | 4.40 |
| AI 식단표 만족도 | 3.84 | 4.56 |
| 1~2점 응답 건수 | 34 | 4 |
| 레시피 일일 한도에 걸린 사용자 | 8명 | 1명 |
| 같은 영수증 재업로드 | 9건 | 4건 |
| 레시피 생성→재료 차감 시간(중앙값) | 98초 | 46초 |

**개선:** 외부 테스터가 처음 사용하는 화면에서 막히는 지점을 발견해 코치 마크, 생성 한도 안내, 부족 재료 표시 등을 보완했습니다. 완료율뿐 아니라 이벤트·별점·후기를 함께 분석했습니다.

**남은 과제:** 식단표 화면 기준 생성 시간 중앙값은 21.8초→45.7초로 증가했고 영수증 품목 수정률도 6.5%→23.6%로 증가했습니다. 식단표 구조 개선 후 내부 평균 생성 시간은 29.3초→16.0초였으나 운영 재측정 전입니다. 과제 완료는 1차 레시피 17/18·영수증 16/16·식단표 19/19, 2차 레시피 14/15·영수증 15/16·식단표 15명 완료(시작 기록 1건 누락)입니다.

> 사용성 테스트 전용 계정 이벤트를 동일 SQL로 집계했습니다. 표본이 작고 반복 참여에 따른 익숙해진 효과가 있을 수 있으며 실제 전체 서비스 지표가 아닙니다.

<details>
<summary>사용성 테스트 과제 화면 및 프론트 성능 개선</summary>

<img src="docs/assets/readme/usability-test.png" alt="사용성 테스트 과제" width="300" />

- 공통 레이아웃 지연 로딩 적용 후 측정 대상 10개 화면 초기 JS 8~41KB 감소, 장바구니 TBT 800→495ms.
- 폐기 기록 화면 점진 렌더링 후 Lighthouse 점수 47→68, TBT 2,474→322ms.
- 측정 환경 및 표본에 한정된 팀 내부 결과이며 4G 조건의 성능 목표와 저사양 기기 검증은 남았습니다.

</details>

## 10. 협업 방식 및 역할 분담

- `main`은 안정 버전, `dev`는 통합·테스트 브랜치로 운영하고 작업 브랜치에서 PR을 생성합니다.
- GitHub Issue·PR·리뷰와 CI 검사를 통해 변경 사항을 관리합니다.
- 한글 개발자용·영문 에이전트용 문서를 함께 관리하고 정책·API·ERD·QA의 정합성을 점검합니다.
- 기능별 QA 시나리오와 실제 사용자 테스트를 활용해 결함과 개선 사항을 추적합니다.

| 팀원 | 주요 기여 |
| --- | --- |
| 이준호 | PO·디자인·FE 리드, 인증/온보딩/구독 BE, 이벤트 수집 모듈, 화면 퍼블리싱과 성능 개선, 사용자 테스트 기획 |
| 한윤수 | 식단표 비동기 생성과 달력·끼니 관리 BE, Blue/Green 배포 및 CI/CD, Flyway·Clock·환경변수 검사 |
| 김재연 | 냉장고 BE/FE 및 재료 사전·계량 환산, 동시성 처리, QA 시나리오 534개, 사용성 테스트 준비와 집계 |
| 최유리 | 공유 레시피·장바구니 BE/FE, 재료별 환산과 자동 차감 연동, 스냅샷 페이징, 이미지 압축·HEIC 변환, 문서 동기화 및 README |
| 이상호 | 알림 BE/FE, 운영·신고·제재 및 구독 연동, 배치 충돌 대응과 회귀 검증 |
| 김종수 | BE 초기 구조·공통 설정·ERD, AI 레시피 BE/FE, TTS 캐시·동시 요청 합치기, AI 품질 평가 및 부하 테스트 |
| 이동준 | 영수증·식비·OCR BE 담당 |

[Git 컨벤션](docs/developer/git-convention.md) · [QA 시나리오](docs/developer/qa/README.md) · [개발 문서](docs/README.md)

## 11. 실행 방법 및 관련 문서

실행 환경: Java 21, Node.js 20.9 이상, pnpm 10.15.0, Docker Compose.

```bash
git clone https://github.com/likelion-backendschool-9th/REMAKE.git
cd REMAKE
git switch dev
```

백엔드: `backend/.env.example`을 참고해 로컬 `.env`와 필요한 환경변수를 설정한 뒤 실행합니다.

```bash
cd backend
docker compose up -d
./gradlew bootRun
```

별도 터미널에서 프론트 실행 (`frontend/.env.example` 참고):

```bash
cd frontend
corepack enable
pnpm install
pnpm dev
```

프론트 기본 주소는 `http://localhost:3000`입니다. 실제 인증·AI·결제 등 외부 연동에는 별도 키 설정이 필요합니다. 비밀값은 저장소에 커밋하지 않습니다. PWA 확인은 `pnpm build && pnpm start`로 진행합니다. 자세한 환경은 아래 개발 문서를 참고하세요.

| 문서 | 링크 |
| --- | --- |
| 개발 문서 목록 | [docs/README.md](docs/README.md) |
| 백엔드 테스트 | [backend-testing.md](docs/developer/backend-testing.md) |
| ERD | [erd.md](docs/developer/erd.md) |
| API 요약 | [api-summary.md](docs/agent/spec/api-summary.md) |
| 이벤트 정의 | [events.md](docs/agent/spec/events.md) |
| 배포 | [deployment.md](docs/developer/deployment.md) |
| 프론트엔드 안내 | [frontend/README.md](frontend/README.md) |
| Figma | [REMAKE 디자인](https://www.figma.com/design/SUygagihEjSRShC0qLGx3U/REMAKE) |

## 12. 프로젝트 회고

<details>
<summary>이준호</summary>

외부 테스트와 이벤트 분석으로 화면에 익숙한 개발자가 놓친 병목을 찾았습니다. 이슈 없이 작업한 탓에 맥락 공유가 어려웠고 공통 기능 추가 시 성능 측정도 늦었습니다. 앞으로는 작은 작업도 이슈로 남기고 기능과 성능을 함께 측정하겠습니다.

</details>

<details>
<summary>한윤수</summary>

배포 성공과 기능 동작이 다르다는 사실을 경험했습니다. 식단표의 구조적 원인을 늦게 발견해 검증 시간이 부족했지만, 재현과 측정을 통해 서버와 AI의 역할을 재설계했습니다. 팀 규칙은 자동 검사로 보장하고 외부 연동은 배포 후 실제 요청으로 확인하겠습니다.

</details>

<details>
<summary>김재연</summary>

QA 시나리오와 직접 재현을 통해 명세·코드·운영 데이터의 연결이 중요하다는 점을 배웠습니다. 병합 충돌과 실기기 검증 지연이 아쉬웠습니다. 테스트 기준을 개발 초기에 정하고 여러 영역에 걸친 결정에는 담당자와 기한을 명확히 하겠습니다.

</details>

<details>
<summary>최유리</summary>

문서 관리의 핵심은 단순 최신화가 아니라 팀의 공통 작업 기준을 유지하는 일임을 배웠습니다. 정책 변경 전에 연관 데이터 흐름과 FE/BE 경계를 파악하지 못해 재작업이 생겼습니다. 재료 환산처럼 도메인 특성이 중요한 문제는 정확도와 예외를 함께 고려하고, 근거 있는 범위에서 자동화하며 한계를 사용자에게 전달하겠습니다.

</details>

<details>
<summary>이상호</summary>

알림의 도메인 규칙과 SQL·문구·테스트를 함께 맞추고 DB 제약으로 배치 충돌을 다루었습니다. 초기 공통 멱등 패턴과 의존 PR 관리가 부족했습니다. 조회와 상태 변경을 분리하고 배포 토폴로지 변화에 따른 트랜잭션 범위를 검토하며 블로커를 명확히 기록하겠습니다.

</details>

<details>
<summary>김종수</summary>

AI 응답을 서버에서 재검증하고 RAG 도입 여부를 블라인드 평가로 판단했습니다. 단위와 재료명 등 공통 기준을 초기에 정하지 못해 후반 수정이 커졌습니다. 평가 기준을 먼저 세우고 운영 제약에 맞춰 설계하며 팀이 함께 이해하고 변경할 수 있는 구조와 문서를 만들겠습니다.

</details>
