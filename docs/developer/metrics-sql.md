# 지표 SQL (M00–M20)

> 에이전트용 영문: [`docs/agent/metrics-sql.md`](../agent/metrics-sql.md)

[`events.md`](../agent/spec/events.md) Metrics(지표 21개)를 `events` 테이블에서 바로 조회하는 읽기 전용 SQL입니다(이슈 #186 / WBS 8.4).

## 범위

| 포함 | 제외 |
| --- | --- |
| M00–M20 SQL (`events` 직접 조회) | 어드민 API·대시보드 UI (#93, #117) |
| 실제 데이터만 (`is_seed = false`) | 데모 시드 — [`demo-seed.md`](demo-seed.md) (#187) |
| 기간 `[period_from, period_to)` | `event_daily_stats` 테이블 (ERD에서 삭제) |
| 분모 0이면 rate는 `NULL` | 이벤트 이름·계산식 임의 변경 |

계산식과 이벤트 이름은 `events.md`만 따릅니다. 편의상 이름을 바꾸지 마세요.

## 파일

| 경로 | 역할 |
| --- | --- |
| [`backend/sql/metrics/core_metrics_m00_m20.sql`](../../backend/sql/metrics/core_metrics_m00_m20.sql) | 지표마다 SELECT 블록이 있는 단일 파일 |
| [`backend/sql/metrics/usability_test_tasks.sql`](../../backend/sql/metrics/usability_test_tasks.sql) | 사용성 테스트 과제 결과(#378), [사용성 테스트 과제](#사용성-테스트-과제-378) 참고 |
| [`backend/sql/metrics/usability_test_satisfaction.sql`](../../backend/sql/metrics/usability_test_satisfaction.sql) | 사용성 테스트 만족도 점수(#441), [사용성 테스트 만족도](#사용성-테스트-만족도-441) 참고 |
| [`backend/sql/metrics/usability_test_bug_reports.sql`](../../backend/sql/metrics/usability_test_bug_reports.sql) | 사용성 테스트 버그 신고(#460), [사용성 테스트 버그 신고](#사용성-테스트-버그-신고-460) 참고 |
| [`backend/sql/metrics/usability_test_event_check.sql`](../../backend/sql/metrics/usability_test_event_check.sql) | 사용성 테스트 이벤트 점검: 이벤트 80개 전체와 공통 필드(#196), [사용성 테스트 이벤트 점검](#사용성-테스트-이벤트-점검-196) 참고 |
| [`backend/sql/ops/usability_test_round2_cleanup.sql`](../../backend/sql/ops/usability_test_round2_cleanup.sql) | 지표가 아님: 2차 전에 tester01~20의 데이터를 지움(쓰기, 끝은 ROLLBACK), [2차 전: 테스터 데이터 정리](#2차-전-테스터-데이터-정리) 참고 |

## 실행 방법

1. 앱 PostgreSQL에 접속합니다(로컬: `backend/docker-compose.yml` + `backend/.env`).
2. `backend/sql/metrics/core_metrics_m00_m20.sql`을 엽니다.
3. 실행할 블록의 `params` CTE에서 `period_from` / `period_to`를 맞춥니다(한국 로컬 시각, 반개구간). M15에는 `as_of`도 있습니다. 확인할 날이 그 날짜보다 이전인 가입만 분모에 넣습니다.
4. **지표 블록을 하나씩** 실행합니다(파일 전체를 한 번에 돌리는 스크립트가 아닙니다).
5. 같은 `params` CTE의 `testers_only`: `false`(기본값)는 모든 회원을 셉니다(어드민 API 61–63과 같음). `true`로 바꾸면 사용성 테스트 계정 tester01~20(`users.provider = 'TEST'`, `usability_test_*.sql` 파일들과 같은 계정)만 셉니다. 테스트 날(12/2 1차, 12/7 2차)에는 `true`로 돌려서, 그날 쓰인 실제 계정(운영 로그인 확인 등)과 스모크·예비 계정 tester21~24를 뺍니다. 하루 테스트라 M15 리텐션처럼 긴 기간이 필요한 지표는 비어 있을 수 있습니다.

기간 프리셋(어드민 API 61–63과 같은 의미):

| 프리셋 | `period_from` | `period_to` |
| --- | --- | --- |
| `TODAY` | 오늘 00:00 | 내일 00:00 |
| `LAST_7_DAYS` | 7일 전 00:00 | 오늘 00:00(또는 일 단위로 자른 지금) |
| `LAST_30_DAYS` | 30일 전 00:00 | 오늘 00:00 |

`psql` 예:

```bash
psql "$DATABASE_URL" -f backend/sql/metrics/core_metrics_m00_m20.sql
# 실제로는 params를 고친 뒤 블록 하나만 대화형으로 실행하는 편이 안전합니다.
```

## 지표 목록

| ID | 이름 | 주요 이벤트 | 비고 |
| --- | --- | --- | --- |
| M00 | 소비기한 내 소진율 | E25–E27 | `ROLLUP`으로 전체·카테고리 |
| M01 | 가입 후 24시간 내 온보딩 | E11–E13 | 단계 이탈 보조 쿼리 |
| M02 | 가입 후 24시간 내 첫 재료 | E11, E22 | |
| M03 | OCR 성공률 | E30, E31 | 업무 거절 코드는 별도 집계 |
| M04 | OCR 품목 수정률 | E34, E76 | `(edited+deleted)/ocr_item_count` |
| M05 | 영수증 vs 수동 등록 시간 | E22, E34 | 중앙값·비율 |
| M06 | 임박 알림 → 확인 | E66–E68 | 같은 캘린더일(`occurred_at::date`, KST 로컬 `timestamp`) |
| M07 | 임박 재료 소진율 | E25–E27 | `danger`/`soon` (+ expired 전부) |
| M08 | 레시피 생성 → 요리 | E40, E49 | `recipe_id` 기준 |
| M09 | AI 성공률(종류별) | E40/41, E53/54, E80/81 | 재료 부족: `NO_INGREDIENTS` + `MEAL_PLAN_NO_INGREDIENTS` |
| M10 | 응답 시간 p50/p95 | M09 + OCR | `duration_ms` |
| M11 | 식단표 → 칸 열람 | E53, E58 | 생성 후 7일 이내 |
| M12 | 장바구니 → 냉장고 | E34, E62, E65, E82 | 사용자 삭제는 보조 |
| M13 | 공유 작성 완료율 | E71, E72 | |
| M14 | 공유 저장율·신고율 | E44, E70, E74 | `save_source=shared` |
| M15 | D1·D7·WAU | E01, E11 | 가입일 코호트. 분모는 확인할 날이 `as_of`보다 이전인 가입만. 없으면 rate는 `NULL` |
| M16 | 호출 수·한도 소진 | E07, E30/31, E40/41, E53/54, E75, E80/81 | |
| M17 | 핵심·영수증 퍼널 | E09, E11, E13, E22, E40, E49, E28, E34 | 고유 사용자 |
| M18 | 버린 식재료 금액 | E26 | `has_price=true` 합 |
| M19 | 소비 패턴 이용률 | E35, E38 | |
| M20 | 오류 노출률 | E02, E03 | `error_code` × `screen_name`; 분모는 해당 `screen_name`의 `screen_viewed` |

## 검증 예시

| 확인 | 기대 |
| --- | --- |
| `events`가 비어 있음 | 건수 0, rate 전부 `NULL` |
| 기간 안 행이 모두 `is_seed = true` | 위와 같음(실제 지표에 안 잡힘) |
| 실제 `ingredient_used` 1건 + `ingredient_discarded` 1건 | M00 전체 rate `0.5` |
| 분모 0(예: `shared_recipe_viewed` 없음) | M14 rate `NULL` |
| 탈퇴 회원의 `user_id`가 이벤트에 남음 | 그대로 집계(FK 없음, 설계) |

## SQL 완료와 데이터 축적

이 파일이 끝났다 = **조회 계약**이 맞춰진 것입니다. CLIENT 배치 전송(#332)이나 데모 DB에 시드를 이미 넣었다는 뜻은 아닙니다. 시연용 `is_seed = true` 행은 [`demo-seed.md`](demo-seed.md)(#187)를 따릅니다. 부족한 발행은 해당 이슈에 연결하고, 차트를 채우려고 필터를 약하게 하거나 이벤트 이름을 바꾸지 마세요.

어드민 API 61–63은 같은 계산식을 나중에 쓰면 됩니다. 이 작업은 그 엔드포인트를 만들지 않습니다.

## 사용성 테스트 과제 (#378)

`usability_test_tasks.sql`은 12/2 1차 사용성 테스트의 과제(① AI 레시피, ② 영수증 등록, ③ AI 식단표, 2026-12-01부터 테스터가 하는 순서) 결과를 그룹별로 셉니다. M00–M20과 달리 테스트 계정만 대상으로 합니다.

| 규칙 | 값 |
| --- | --- |
| 계정 | `users.provider = 'TEST'`, `provider_user_id`가 `tester01`~`tester20`만. 그룹은 개발자=01~10, 일반인=11~20. `tester21`~`tester24`(스모크·예비)와 실제 사용자는 세지 않음 |
| 시드 | `is_seed = false`만 |
| 기간 | 블록마다 `[period_from, period_to)`, 기본값은 12/2 하루(한국 시각). 그룹이 다른 시각에 시작하면 시간대마다 따로 실행 |
| 블록 | U1 과제·그룹별 시도·성공·이탈·걸린 시간(초), U2 `error_code`별 실패 이유, U3 테스터별 상세, U4 과제 이벤트가 쌓였는지 확인, U5 과제·그룹별 서버 처리 시간(`duration_ms`), U6 그룹별 AI 레시피 진행 단계(생성 → 요리 완료 → 차감) |

과제 이벤트: 시작은 `receipt_scan_started` / `recipe_generate_started` / `meal_plan_generate_started`(CLIENT), 성공은 `receipt_saved` / `recipe_generated` / `meal_plan_generated`, 실패는 `receipt_scan_failed` / `recipe_generate_failed` / `meal_plan_generate_failed`(SERVER)입니다. 과제 ②(영수증)는 중간 단계로 `receipt_scan_succeeded`(E30)도 함께 셉니다.

숫자 읽는 법:

- 시도 = 시작 이벤트가 있는 사용자. CLIENT 시작 이벤트가 없으면 시도는 0이므로 `result_users`(성공 또는 실패 이벤트가 있는 사용자)를 봅니다.
- 이탈 = 시작했지만 성공 이벤트가 없는 사용자. `abandoned_with_fail`은 실패 화면까지 본 경우, `abandoned_no_result`는 결과 이벤트가 전혀 없는 경우입니다.
- 걸린 시간 = 첫 시작부터 첫 성공까지(초). 시작은 기기 시계, 성공은 서버 시계라 음수(시계 어긋남)는 중앙값·최솟값·최댓값에서 빼고 `clock_skew_users`(시작~성공)와 `mid_clock_skew_users`(시작~E30)로 셉니다.
- 다시 시도한 사용자도 한 명으로 셉니다.
- `receipt_saved`(E34)가 배포되지 않았으면 과제 ②(영수증)는 성공이 0명이고 시작한 사람이 모두 이탈로 나옵니다. 이때는 스캔 성공(E30)을 성공으로 읽습니다: `mid_step_users`, `mid_among_attempted`, `mid_median_sec`·`mid_min_sec`·`mid_max_sec`(시작부터 E30까지).
- `success_among_attempted`는 시작 이벤트도 있고 성공 이벤트도 있는 사용자 수입니다. `attempted_users`와 이 열로 "시도한 N명 중 M명"을 적습니다. CLIENT 시작 이벤트가 유실되면 `success_users`가 `attempted_users`보다 클 수 있습니다.
- `tester21`~`tester24`로 스모크를 돌리면 그룹 이름은 "일반인"으로 찍힙니다. 무시해도 됩니다. 숫자는 맞습니다.
- 실패 이유(U2): `OCR_UPSTREAM_ERROR`, `OCR_TIMEOUT`, `AI_UPSTREAM_ERROR`, `AI_TIMEOUT`, `INTERNAL_ERROR`(식단표 생성 작업의 예상 못 한 예외), `SERVICE_UNAVAILABLE`은 "서버·외부 장애", `AI_INVALID_RESPONSE`는 "AI 응답 검증 실패", 그 밖은 "사용자·업무 거절"로 나눕니다.
- 결과는 "N명 중 M명"으로 적습니다. 그룹당 10명이라 작은 차이는 의미를 두지 않습니다.
- 서버 처리 시간(U5): SERVER 결과 이벤트의 `duration_ms`를 성공·실패로 나눠 봅니다. 영수증 분석(`receipt_scan_succeeded` / `receipt_scan_failed`), AI 레시피 생성·다시 받기(`recipe_generated` / `recipe_generate_failed`), AI 식단표 작업의 접수부터 작업 끝까지(`meal_plan_generated` / `meal_plan_generate_failed`)입니다. 요청 하나에 서버가 쓴 시간이고, 테스터가 화면에서 기다린 시간(U1)과는 다릅니다. 같은 SQL로 1차와 2차를 비교합니다(#436 B3). Gemini 속도는 시간대와 무료 한도에 따라 달라지므로 `median_sec`와 `p95_sec`를 U2의 서버 쪽 실패와 함께 읽습니다. 숫자로 된 `duration_ms`가 없는 행은 시간에서 빼고 `no_duration_events`로 셉니다.

- AI 레시피 진행 단계(U6): #369에 따라 레시피 과제를 "생성까지 18명, 차감까지 17명"처럼 단계별 인원으로 적습니다. 그룹별로 생성을 시작한 사람(`recipe_generate_started`), 레시피를 받은 사람(`recipe_generated`), 요리 완료를 누른 사람(`cook_completed`), 차감까지 간 사람을 셉니다. 차감 = `deducted_count`가 1 이상이고 `from_meal_plan`이 true가 아닌 `cook_completed`로, 테스트 화면의 과제 확인(#491)과 같은 기준이며 어느 레시피든 셉니다. `stopped_after_generate`는 생성만 하고 차감까지 가지 않은 사람, `meal_plan_cook_only`는 식단표 요리만 하고 다른 레시피로는 요리하지 않은 사람(다른 레시피로 요리했지만 차감이 0건인 사람도 빠짐), `median_generate_to_deduct_sec`는 첫 `recipe_generated`부터 첫 차감까지 걸린 시간의 중앙값입니다(둘 다 서버 시각). 첫 차감이 첫 `recipe_generated`보다 앞선 사람(저장한 레시피로 먼저 요리한 경우)은 이 중앙값에서 빠집니다. 테스트 흐름에서는 거의 없습니다.

## 사용성 테스트 만족도 (#441)

`usability_test_satisfaction.sql`은 테스터가 과제 3개를 끝낸 뒤 저장한 점수와 과제별 후기(`test_satisfaction_scores`, `test_satisfaction_reviews`, ERD 참고)를 읽습니다. `usability_test_tasks.sql`처럼 테스트 계정만 대상으로 합니다.

| 규칙 | 값 |
| --- | --- |
| 계정 | `users.provider = 'TEST'`, `provider_user_id`가 `tester01`~`tester20`만. 그룹은 개발자=01~10, 일반인=11~20. `tester21`~`tester24`는 세지 않음 |
| 회차 | 블록마다 `round_no`, 기본값 1(12/2). 2는 12/7 테스트. 회차는 서버가 날짜로 정함. S6은 `period_from`·`period_to`도 있어 2차는 2026-12-07 ~ 2026-12-08로 같이 바꿈 |
| 블록 | S0 테스트 전에 tester01~20이 이미 가진 행(0이어야 함), S1 질문·그룹별 응답 인원·평균·1~5점 분포, S2 테스터별 답한 질문 수(폼을 건너뛴 사람 찾기), S3 과제·그룹별 평균(그 과제 질문 4개에 모두 답한 테스터), S4 12개 밖의 질문 코드가 있는지(비어 있어야 함), S5 과제별 후기 글(테스터·그룹 포함), S6 테스터별 점수와 과제 3개 성공 이벤트 나란히 보기 |

숫자 읽는 법:

- 척도는 1(전혀 아니에요)~5(아주 그래요). 평균이 높을수록 좋습니다. 질문은 테스터가 하는 순서대로 과제별로 묶여 있습니다: `recipe_*` ① AI 레시피, `receipt_*` ② 영수증, `meal_*` ③ AI 식단표.
- S2를 먼저 실행합니다. 폼을 열지 않은 테스터는 행이 없으므로 S1 평균은 답한 사람만 셉니다.
- 결과는 "N명 평균 X.X점"으로 적습니다. 그룹당 10명이라 작은 차이는 의미를 두지 않습니다.
- 후기 글(S5)은 자유 입력입니다. 테스터가 실수로 개인정보를 쓸 수 있으니 SQL 도구에서만 읽고, 이슈나 채팅에 그대로 붙여 넣지 않습니다.
- 화면은 테스터가 과제를 끝냈는지 확인하지 않고 점수를 저장합니다("완료"는 테스터가 직접 누르는 체크이고, `/test/rating`은 주소로 바로 열 수 있습니다). S6의 `all_tasks_succeeded`로 과제 3개를 모두 끝낸 테스터의 점수와 나머지를 나누고, 결과를 적을 때 어느 쪽을 쓴 값인지 밝힙니다.
- 테스트 전(12/2 전)에 운영 DB에서 S0을 실행합니다. 서버는 12/7 전 날짜를 모두 1차로 저장하므로, 그전에 누가 `tester01`~`tester20`으로 점수를 저장해 두면 1차 결과에 들어가고 그 테스터는 입력 화면 대신 평가를 마친 안내(`/test/rating/finished`, #472)로 넘어갑니다. S0에 행이 나오면 팀이 합의한 뒤에만 지웁니다: `DELETE FROM test_satisfaction_scores WHERE user_id IN (SELECT id FROM users WHERE provider = 'TEST' AND provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$')`, `test_satisfaction_reviews`도 같은 방식입니다. `tester21`~`tester24`는 세지 않으므로 이 계정으로 하는 스모크는 안전합니다.

## 사용성 테스트 버그 신고 (#460)

`usability_test_bug_reports.sql`은 테스터가 테스트 중 "버그 신고" 시트로 보낸 신고(`test_bug_reports`, ERD 참고)를 읽습니다. 다른 사용성 테스트 파일처럼 테스트 계정만 대상으로 합니다.

| 규칙 | 값 |
| --- | --- |
| 계정 | `users.provider = 'TEST'`, `provider_user_id`가 `tester01`~`tester20`만. 그룹은 개발자=01~10, 일반인=11~20. `tester21`~`tester24`는 세지 않음 |
| 회차 | 블록마다 `round_no`, 기본값 1(12/2). 2는 12/7 테스트. 회차는 서버가 날짜로 정함 |
| 블록 | B0 테스트 전에 tester01~20이 이미 가진 신고(0이어야 함), B1 회차의 모든 신고(심각도, 페이지, 내용, 테스터, 그룹)를 심각한 것부터, B2 심각도·그룹별 신고 수와 테스터 수, B3 페이지(쿼리를 뺀 경로)·심각도별 신고 수 |

결과 읽는 법:

- 심각도는 테스터가 고릅니다(`critical` 앱을 못 쓰겠어요, `high` 이 기능을 못 끝냈어요, `medium` 되기는 하는데 이상해요, `low` 글자나 모양이 이상해요, #369). 이슈로 올리기 전에 팀이 다시 확인합니다.
- 내용은 자유 입력입니다. 테스터가 실수로 개인정보를 쓸 수 있으니 SQL 도구에서만 읽고, 이슈나 채팅에 그대로 붙여 넣지 않습니다. 이슈를 쓸 때는 증상을 직접 다시 적습니다.
- 보낼 때마다 한 행이라 같은 문제가 두 번 나올 수 있습니다. B1은 테스터·시각 순으로 나란히 보여 줍니다.
- 서버 저장이 실패한 신고는 그 기기의 `/test` 목록에만 "서버 저장 안 됨"으로 남습니다. 기기를 초기화하기 전에 그 기기에서 `/test`를 열어 표시된 신고만 옮겨 적습니다. 나머지는 이미 테이블에 있습니다.
- 테스트 전(12/2 전)에 운영 DB에서 B0을 실행합니다. 행이 나오면 팀이 합의한 뒤에만 지웁니다: `DELETE FROM test_bug_reports WHERE user_id IN (SELECT id FROM users WHERE provider = 'TEST' AND provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$')`.

## 사용성 테스트 이벤트 점검 (#196)

`usability_test_event_check.sql`은 테스트에서 나와야 할 이벤트가 제대로 쌓였는지 확인합니다. 빠지거나 두 번 쌓인 이벤트를 2차(12/7) 전에 고쳐서 배포하기 위한 파일입니다. `usability_test_tasks.sql`의 U4는 과제 이벤트 10개만 보고, 이 파일은 [`spec/events.md`](../agent/spec/events.md)의 이벤트 80개 전체와 공통 필드를 봅니다. 계정·시드 조건·기간은 `usability_test_tasks.sql`과 같습니다.

| 규칙 | 값 |
| --- | --- |
| 계정 | `users.provider = 'TEST'`, `provider_user_id`가 `tester01`~`tester20`인 계정만. `tester21`~`tester24`로 사전 점검할 때는 `testers` 조건(주석 줄)을 바꿉니다 |
| 시드·기간 | `is_seed = false`, 블록마다 `[period_from, period_to)`, 기본값은 12/2 하루 전체(한국 시간). `user_id`가 없는 이벤트(로그인 전)는 세지 않습니다 |
| 블록 | V1 이벤트별 행 수와 사용자 수(80개 전체와 계약에 없는 이름), V2 이벤트별 중복 의심, V3 중복 의심 한 건씩(테스터·시각·간격), V4 이벤트별 비어 있는 공통 필드, V5 속성의 개인정보 의심, V6 출처별 전송 지연 |

결과 읽는 법:

- V1: 테스터가 거치는 흐름의 이벤트가 0행이면 그 이벤트가 빠진 것입니다. 화면의 `track()`(CLIENT)이나 서버 발행 지점(SERVER)을 확인합니다. 테스트에서 쓰지 않는 화면(구독, 계정 삭제, 공유, 신고)의 이벤트는 0일 수 있습니다. `wrong_source_rows`는 0이어야 하고, `not in contract` 행이 없어야 합니다.
- V2·V3: `exact_dup_rows`는 앞 행과 `occurred_at`까지 같은 행으로, 보통 CLIENT 묶음이 두 번 전송된 경우입니다. `near_dup_rows`는 같은 이벤트·속성이 2초 안에 다시 쌓인 행으로, SERVER라면 한 행동이 두 번 기록된 것입니다. 실제로 반복된 경우(두 번 누름, 같은 화면을 다시 엶)도 있으니 이슈를 올리기 전에 V3에서 한 건씩 봅니다.
- V4: SERVER 이벤트는 같은 요청의 `X-Client-Platform`·`X-App-Version` 헤더로 `platform`·`app_version`을 채웁니다(#196 COM-15 수정 뒤부터, 그 전에 쌓인 행은 비어 있음). 요청이 없는 스케줄·비동기 작업은 비어 있고, SERVER 이벤트의 `session_id`는 늘 비어 있습니다. `core_metrics_m00_m20.sql`의 지표 중 이 열을 쓰는 것은 없습니다. `screen_null_unexpected`는 화면 없이 기록된 SERVER 행 수에서, 코드가 원래 화면 없이 기록하는 이벤트(스케줄·비동기 작업과 E89)를 뺀 값입니다.
- V5: 모든 열이 0이어야 합니다. 속성 키와 행 수만 보여 줍니다. 필요할 때만 `first_event_id`로 행을 열어 보고, 속성 값을 이슈나 채팅에 붙여 넣지 않습니다.
- V6: CLIENT 이벤트는 묶어서 보내므로 몇 초 늦는 것은 정상입니다. `negative_rows`는 기기 시계가 서버보다 빠른 경우이고, `over_10min_rows`는 기기에 남아 있다가(오프라인, 탭 닫음) 나중에 보내진 이벤트입니다.

로컬 DB에서 `tester01`의 12/2 이벤트로 확인했습니다. 모든 블록이 실행되고, V4에서 SERVER 이벤트 3개(E09, E11, E13)가 `session_id`·`platform`·`app_version` 없이 나왔습니다. 롤백하는 트랜잭션에 가짜 행을 넣어 보니 V1은 계약에 없는 이름을, V2·V3는 같은 시각 중복과 1초 간격 중복을, V5는 `@`·한글이 든 값과 중첩된 값을 잡았습니다.

## 2차 전: 테스터 데이터 정리

`backend/sql/ops/usability_test_round2_cleanup.sql`은 tester01~20이 1차(12/2)에 만든 데이터를 지우고 냉장고 시드 재료 15개를 다시 넣습니다. 같은 계정으로 2차(12/7)를 같은 상태에서 시작하려는 것입니다. 이 폴더에서 유일하게 데이터를 바꾸는 파일이라 `metrics/`가 아니라 `backend/sql/ops/`에 둡니다.

| 항목 | 내용 |
| --- | --- |
| 지우는 것 | 레시피(저장·공유 포함, 다른 사용자가 저장한 테스터 레시피도), 식단표, 영수증과 같은 영수증 재등록 방지 기록(`receipt_first_applications`), 재료와 재료 기록, 직접 입력 지출, 장바구니, 알림, 생성 횟수 기록(`usage_logs`) |
| 남기는 것 | `users`, `events`, 만족도 점수·후기(`reset_score_round`를 정하지 않았을 때), 버그 신고(`round`로 나뉨), 온보딩, 요금제, 관리자 지급 횟수 |
| 대상 | `tester_pattern`(기본 tester01~20). `'^tester(0[1-9]\|1[0-9]\|2[0-4])$'`로 바꾸면 서버 확인용·예비 계정 tester21~24도 정리합니다 |
| 점수(선택) | `reset_score_round`(기본 `NULL`, 모두 남김). 1이나 2로 정하면 그 회차의 만족도 점수·후기를 지워 테스터가 그 회차 평가를 다시 낼 수 있습니다 |
| 이미지 | 영수증·공유 레시피 이미지는 앱처럼 삭제 대기열(`receipt_image_deletions`, `shared_recipe_photo_deletions`)에 넣습니다 |
| 시드 | 지난 테스트 계정 냉장고 시드(#376, #717에서 삭제)와 같은 재료 15개(식재료 10개 + 기본 양념 5개). 소비기한은 `seed_base_date`(기본 2026-12-07)부터 셉니다 |

필요한 이유:

- `/test`의 식단표 과제는 달력에 식단이 보이면 바로 자동 체크됩니다(#453). 1차 식단표가 남아 있으면 2차 테스터가 새 식단표를 만들기도 전에 체크와 "평가하기" 토스트(#472)를 받습니다.
- 식단표 횟수는 한 달 단위이고 같은 영수증 이미지는 두 번째 등록이 막히므로, 정리하지 않으면 2차가 1차와 같은 조건이 되지 않습니다.
- 별점 페이지는 이번 회차 점수 12개를 이미 저장한 테스터를 "이미 평가함" 안내(#472)로 보냅니다. 회차는 서버가 날짜로 정하므로(2026-12-07부터 2차) 아무것도 지우지 않아도 2차는 빈 상태로 시작합니다. `reset_score_round`는 어떤 회차를 다시 내게 할 때만 정합니다(예: 1차 전에 계정을 확인하다 저장한 점수를 지울 때 1). 실제 1차 결과가 쌓인 뒤에는 1로 정하지 않습니다. 결과가 지워집니다.

실행 방법:

1. 1차 결과(`usability_test_tasks.sql`, `usability_test_satisfaction.sql`, `usability_test_bug_reports.sql`)를 먼저 뽑아 저장합니다.
2. `SHOW timezone;`이 `Asia/Seoul`인지 확인합니다. 파일 0번에서 `seed_base_date`를 테스터가 계정을 쓰는 날로 정하고, 필요하면 `tester_pattern`과 `reset_score_round`도 정합니다.
3. 운영 DB에서 파일 전체를 실행합니다. 끝이 `ROLLBACK`이라 바뀌지 않습니다. 0번의 막힘 확인 두 줄이 0이고, 마지막 결과가 테스터마다 재료 15, 나머지 0(`reset_score_round` 회차의 점수·후기도 0)인지 봅니다. 그다음 `ROLLBACK`을 `COMMIT`으로 바꿔 다시 실행합니다. 커밋 전에 팀의 합의를 받습니다.
4. 테스터 기기의 `/test`(브라우저 저장소 `remake.test.session`)도 정리합니다.

시드가 재료 10개였을 때 로컬 DB에서 롤백되는 트랜잭션으로 확인했습니다(실제 사용자 4명을 tester01~04로 바꿔 실행). 모든 테스터가 재료 10개, 나머지 0이 되었고 `events`, `users`, 다른 사용자의 레시피·재료는 바뀌지 않았습니다.
