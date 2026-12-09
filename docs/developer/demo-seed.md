# 데모 시드와 시연 시나리오

> 에이전트용 영문: [`docs/agent/demo-seed.md`](../agent/demo-seed.md)

이슈 #187 / WBS 8.5. 실사용자 없이도 핵심 흐름과 M00–M20을 보여줄 수 있게, 가짜 계정·업무 행·`events.is_seed = true` 이벤트를 넣습니다. Flyway 기준 데이터(#60 카테고리·사전)와는 별개입니다.

## 범위

| 포함 | 제외 |
| --- | --- |
| 데모 회원, 냉장고, 영수증, 레시피, 식단, 장바구니, 공유, 알림 | 운영 DB에 자동 적용(Flyway 마이그레이션 아님) |
| `is_seed = true` 이벤트 시드 | 어드민 KPI API·대시보드(#93, #117) |
| 재실행 가능 + 로컬/데모 환경 가드 | 실제 OAuth 비밀값, 실제 토스 billingKey |
| 시연 순서(UI·지표 SQL·주간 보상 Job) | 마크업만으로 API 연동 완료로 보지 않음(#283–#286) |

## 파일

| 경로 | 역할 |
| --- | --- |
| [`backend/sql/demo/seed_demo.sql`](../../backend/sql/demo/seed_demo.sql) | 정리 후 삽입(한 트랜잭션) |
| [`backend/sql/demo/verify_seed_excluded.sql`](../../backend/sql/demo/verify_seed_excluded.sql) | 시드 행 존재와 `is_seed = false` M00 제외 확인 |
| [`backend/sql/demo/run_demo_seed.sh`](../../backend/sql/demo/run_demo_seed.sh) | `backend/.env` 로드, prod 거부, SQL 실행 |

## 실행 환경 구분

- 스크립트는 `backend/sql/demo/`에만 두고 **Flyway로는 절대 적용하지 않습니다**.
- `run_demo_seed.sh`는 `SPRING_PROFILES_ACTIVE`에 `prod`가 있거나 `REMAKE_ENV`가 `prod`/`production`이면 중단합니다. `DEMO_SEED_ALLOW_PROD=1`은 그 셸 검사만 끄고, SQL 가드는 그대로입니다.
- `DB_HOST`가 localhost가 아니거나, 활성 비데모 소셜 회원이 있으면(SSH 터널로 `localhost`에 붙인 경우 포함) `DEMO_SEED_CONFIRM_DB`가 `DB_HOST:DB_PORT/DB_NAME`과 같아야 합니다(`DB_NAME`만으로는 안 됩니다).
- SQL은 `provider = 'TEST'` 계정(#376)이 있거나, `demo-seed-*`가 아닌 회원이 30명 이상이면 중단합니다.
- 정리 단계는 이 스크립트 이벤트(`app_version = 'demo-seed'` / `session_id LIKE 'demo-seed-%'`)만 지웁니다. #376 테스트 계정 시드 이벤트는 건드리지 않습니다.
- 비밀값을 커밋하지 않습니다. 데모 이메일은 null이고, 로그인은 아래 OAuth mock 코드를 씁니다.

## 실행 방법

1. 로컬 Postgres(`backend/docker-compose.yml`)를 띄우고 앱(또는 Flyway)으로 스키마와 #60 기준 데이터가 있게 합니다.
2. 저장소 루트에서:

```bash
chmod +x backend/sql/demo/run_demo_seed.sh
./backend/sql/demo/run_demo_seed.sh
```

호스트에 `psql`이 있으면 그걸 쓰고, 없으면 `remake-postgres` 컨테이너로 SQL을 넣습니다(로그에 컨테이너라고 표시).

3. 다시 실행하면 기존 `demo-seed-*` 회원(및 그 업무 데이터)과 이 스크립트 이벤트만 지운 뒤 다시 넣습니다.

## 데모 계정

로컬 프로필 기본값은 `remake.oauth.mock-enabled=true`라서 OAuth `code`가 곧 `provider_user_id`입니다.

| `provider_user_id` / mock `code` | 역할 | 용도 |
| --- | --- | --- |
| `demo-seed-main` | USER / BASIC | 냉장고·영수증·레시피·식단·장바구니·공유 작성자(계정은 W-2보다 이전) |
| `demo-seed-peer` | USER / BASIC | 공유 저장(랭킹 신호, 계정은 W-2보다 이전) |
| `demo-seed-new` | USER / BASIC | 최근 가입·온보딩만(M01·M02·M15 7일 창) |
| `demo-seed-admin` | ADMIN / BASIC | 운영자 진입(`profile.role`). 지표 API는 아직 보류 |

예시:

```http
POST /api/v1/public/auth/oauth/kakao
Content-Type: application/json

{ "code": "demo-seed-main", "redirectUri": "http://localhost:3000" }
```

## 데이터 목록(시드가 덮는 것)

| 영역 | 시드 내용 | 연결 지표 |
| --- | --- | --- |
| 인증·온보딩 | 가입·단계·완료, 이후 로그인·`app_opened` | M01, M02, M15, M17 |
| 냉장고 | 재료 약 15개(영수증·수동, 임박/위험/여유), 사용·폐기 기록 | 화면 + M00, M05, M07, M18 |
| 영수증 | 영수증 12장(`DEMO-RCPT-001`…); OCR 성공/실패·수정·저장·이탈·목록·패턴 이벤트 | M03–M05, M19 |
| 레시피·요리 | 빠른·커스텀; 저장 레시피 12개(앵커 「데모 닭가슴살 덮밥」); 요리 완료; AI 실패 이벤트 1건 | M08–M10, M16, M17 |
| 식단 | 5일 완료 식단; 아침·저녁 칸 10개 이상; 교체 성공/실패 이벤트 | M09–M11, M16 |
| 장바구니 | 부족분 약 12개(앵커 애호박); 조회·이동·삭제 이벤트 | M12 |
| 알림 | 약 12건(미읽음 임박 혼합 + 식단 완료); 배너·목록 이벤트 | M06 |
| 공유·보상 | 공유글 10개(W-2 정산+보상, W-1, W0 + 볼륨); peer 저장; E75 | M13, M14, M16 |
| 한도·오류 | `quota_exceeded`, `error_shown` | M16, M20 |

## 시드 제외 확인

시드 후 `verify_seed_excluded.sql`은 `has_seed_rows = true`, `seed_has_m00_events = true`여야 합니다. [`metrics-sql.md`](metrics-sql.md)와 같은 `is_seed = false` 조건의 실제 트래픽이 없으면 rate는 `NULL`입니다(“기간 안이 시드뿐”과 동일).

발표용으로 시드만 보고 싶다면 **임시 복사본**에서 `is_seed = false`를 빼고 돌리세요. 그 변경은 커밋하지 않습니다.

## 시연 순서

### A. 제품 화면 시연

1. `demo-seed-main`으로 mock 로그인
2. 냉장고 목록(임박 재료·카테고리)
3. 영수증 `DEMO-RCPT-001` 목록·상세·소비 패턴
4. 저장 레시피 → “데모 닭가슴살 덮밥” → 요리 차감(또는 Gemini 키가 있으면 실생성)
5. 오늘 식단 달력(아침·저녁 칸)
6. 장바구니(식단 부족분 애호박)
7. 알림(임박 미읽음)
8. 랭킹·공유 상세(“시연용 …” 글)
9. 선택: `demo-seed-admin`으로 운영자 진입(마크업. API #93/#117은 보류)

### B. 지표 SQL 시연

1. 시드 실행
2. `verify_seed_excluded.sql` 실행
3. `core_metrics_m00_m20.sql`에서 `LAST_7_DAYS`로 일부 블록 실행 → 시드만 있으면 rate `NULL` / 건수 0
4. 운영·대시보드는 반드시 `is_seed = false`(또는 이후 어드민 API의 `excludeSeed=true`)를 유지한다고 설명
5. 오래된 공유·레시피 시드 이벤트는 월요일 기준이라, 돌리는 요일에 따라 `LAST_7_DAYS` 밖으로 나갈 수 있습니다. 발표 때는 `LAST_30_DAYS`를 쓰거나 일부 지표가 비어 보일 수 있다고 안내하세요. W0 게시 이벤트는 이번 주 안에 둡니다.

### C. 주간 보상 Job

**이미 들어 있는 것(정적):** `date_trunc('week', CURRENT_DATE) - 14`(W-2) 주에 정산·1위(“시연용 된장찌개”)·생성권 +10·시드 `weekly_reward_granted`.

**다음 월요일 스케줄러로 라이브 시연(선택):**

1. 월요일 00:00 KST Job은 **직전 달력 주만** 정산합니다. 더 오래된 미정산 주를 자동으로 메우지 않고, 빈 주도 정산 완료로 남깁니다.
2. 그래서 시드는 **이번 주(W0)** 에 QUICK 레시피(“데모 주간 볶음밥”)·공유글(“시연용 계란볶음밥”)·peer 저장을 넣고, 시각은 이번 주 월요일 00:00~지금 사이(미래 없음)이며 **정산 행은 두지 않습니다**.
3. **다음** 월요일 00:00에 스케줄러가 그 W0(그때의 지난주)를 정산하고, 시드가 아닌 `weekly_reward_granted`를 남깁니다.
4. W-1(“시연용 닭가슴살 덮밥”)은 샘플입니다. 그 주를 지금 당장 정산하려면 그 주가 아직 “지난주”일 때 로컬에서 `FinalizeWeeklyRankingUseCase.finalizePreviousWeek()`를 직접 호출해야 합니다(관리자 API 없음). 운영 DB에서 정산 행을 지우지 마세요.

### D. 구독 시연

토스 **테스트** 키 / 로컬 `remake.toss.mock-enabled=true`로 일반 결제 UI를 씁니다(#170). 이 시드는 billingKey·구독 행을 넣지 않습니다(암호화 키 불일치 방지).

## 관련 문서

- [`metrics-sql.md`](metrics-sql.md) — M00–M20 조회 SQL(#186)
- 이벤트·지표 계약은 에이전트용 [`events.md`](../agent/spec/events.md), 구현 가이드 [`guide/08_event-tracking.md`](guide/08_event-tracking.md)
- [`backend-convention.md`](backend-convention.md) — 주간 랭킹 Job 시각
